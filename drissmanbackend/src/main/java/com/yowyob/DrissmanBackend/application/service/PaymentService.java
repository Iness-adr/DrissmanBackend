package com.yowyob.DrissmanBackend.application.service;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.PayUseCase;
import com.yowyob.DrissmanBackend.application.port.out.AuditPort;
import com.yowyob.DrissmanBackend.application.port.out.EventOutboxPort;
import com.yowyob.DrissmanBackend.domain.event.DomainEvent;
import com.yowyob.DrissmanBackend.application.port.out.EnrollmentPort;
import com.yowyob.DrissmanBackend.application.port.out.OfferRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.PaymentGatewayPort;
import com.yowyob.DrissmanBackend.application.port.out.PaymentGatewayPort.Order;
import com.yowyob.DrissmanBackend.application.port.out.PaymentRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.PaymentRepositoryPort.Tracked;
import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.application.security.EnrollmentAccess;
import com.yowyob.DrissmanBackend.application.security.Permission;
import com.yowyob.DrissmanBackend.application.security.SiteAccess;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.DueInstallment;
import com.yowyob.DrissmanBackend.domain.model.Enrollment;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentStatus;
import com.yowyob.DrissmanBackend.domain.model.OfferTerms;
import com.yowyob.DrissmanBackend.domain.model.Offer;
import com.yowyob.DrissmanBackend.domain.model.Payment;
import com.yowyob.DrissmanBackend.domain.model.QuotaMovement;
import com.yowyob.DrissmanBackend.domain.model.QuotaMovement.Training;
import com.yowyob.DrissmanBackend.domain.model.Settlement;
import com.yowyob.DrissmanBackend.domain.model.SlotFinder;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Paiement et activation automatique.
 *
 * <ol>
 *   <li>Une place est réservée et le paiement enregistré, puis l'ordre est créé dans le Kernel.</li>
 *   <li>Le résultat n'est jamais cru sur parole : l'ordre est relu dans le Kernel, montant compris (RM-009).</li>
 *   <li>Première échéance payée : l'inscription devient active et les minutes sont créditées, dans la même
 *       transaction que l'enregistrement du paiement.</li>
 *   <li>Confirmation tardive d'un paiement abandonné : même traitement s'il reste une place. Sinon l'argent reçu
 *       est signalé au gérant (UNALLOCATED), jamais ignoré.</li>
 * </ol>
 */
@Service
public class PaymentService implements PayUseCase {

    private static final Logger LOGGER = LoggerFactory.getLogger(PaymentService.class);
    /** Au-delà, un paiement sans réponse est abandonné et sa place rendue. */
    private static final Duration ABANDONED_AFTER = Duration.ofHours(24);
    private static final Duration CHECK_INTERVAL = Duration.ofSeconds(30);
    /** Un paiement abandonné reste vérifié toutes les heures pendant sept jours. */
    private static final Duration LATE_WATCH = Duration.ofDays(7);
    private static final Duration LATE_CHECK_INTERVAL = Duration.ofHours(1);
    private static final int CHECK_BATCH = 20;

    private final SiteAccess sites;
    private final EnrollmentAccess access;
    private final TransactionPort transaction;
    private final IdempotencyGuard idempotency;
    private final EnrollmentPort enrollments;
    private final OfferRepositoryPort offers;
    private final PaymentRepositoryPort payments;
    private final PaymentGatewayPort gateway;
    private final AuditPort audit;
    private final EventOutboxPort events;
    private final Clock clock;

    public PaymentService(SiteAccess sites, EnrollmentAccess access, TransactionPort transaction,
            IdempotencyGuard idempotency, EnrollmentPort enrollments, OfferRepositoryPort offers, PaymentRepositoryPort payments,
            PaymentGatewayPort gateway, AuditPort audit, EventOutboxPort events, Clock clock) {
        this.sites = sites;
        this.access = access;
        this.transaction = transaction;
        this.idempotency = idempotency;
        this.enrollments = enrollments;
        this.offers = offers;
        this.payments = payments;
        this.gateway = gateway;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- élève

    @Override
    public Mono<Payment> pay(AuthenticatedUser user, UUID key, UUID enrollmentId, UUID installmentId,
            Payment.Method method, String phone) {
        if (method != Payment.Method.CARD && phone == null) {
            return Mono.error(new DomainException(DomainException.Kind.INVALID, "PHONE_REQUIRED",
                    "Le numéro de téléphone est obligatoire pour Mobile Money."));
        }
        return access.own(user, enrollmentId)
                // L'accès est vérifié ; la suite doit aussi voir l'offre, qui appartient à l'auto-école.
                .flatMap(e -> transaction.execute(user.within(e.organizationId()), () -> idempotency.once(
                        user.userId(), key, List.of("payment", enrollmentId, installmentId, method,
                                String.valueOf(phone)), this::load, Payment::id,
                        () -> reserve(user, enrollmentId, installmentId, method, phone))))
                // Si le Kernel n'avait pas répondu, rejouer la même demande reprend ici, sans double paiement.
                .flatMap(p -> p.pending() && p.orderId() == null ? placeOrder(p) : Mono.just(p));
    }

    private Mono<Payment> reserve(AuthenticatedUser user, UUID enrollmentId, UUID installmentId, Payment.Method method,
            String phone) {
        return enrollments.findForUpdate(enrollmentId).flatMap(e -> {
            if (e.status() != EnrollmentStatus.SUBMITTED && e.status() != EnrollmentStatus.ACTIVE) {
                return Mono.error(e.invalidTransition());
            }
            return enrollments.installments(enrollmentId)
                    .map(all -> payable(all, installmentId))
                    .flatMap(i -> holdSeat(e).then(Mono.defer(() -> payments.insert(Payment.start(e, i, method, phone,
                            clock.instant())))))
                    .flatMap(p -> audited(user, "ELEVE", "PAYMENT_STARTED", null, p));
        });
    }

    private static DueInstallment payable(List<DueInstallment> all, UUID installmentId) {
        DueInstallment wanted = all.stream().filter(i -> i.id().equals(installmentId)).findFirst()
                .orElseThrow(() -> DomainException.notFound("Échéance"));
        if (wanted.paidAt() != null) {
            throw DomainException.conflict("INSTALLMENT_ALREADY_PAID", "Cette échéance est déjà payée.");
        }
        if (all.stream().anyMatch(i -> i.rank() < wanted.rank() && i.paidAt() == null)) {
            throw DomainException.conflict("PREVIOUS_INSTALLMENT_DUE", "Payez d'abord l'échéance précédente.");
        }
        return wanted;
    }

    /** La place est prise avant de payer : personne ne paie une offre devenue complète entre-temps. */
    private Mono<Void> holdSeat(Enrollment e) {
        if (e.seatHeld()) return Mono.empty();
        return offers.takeSeat(e.offerVersionId())
                .flatMap(taken -> taken ? enrollments.update(e.holdSeat()).then() : Mono.error(Offer.fullError()));
    }

    private Mono<Payment> placeOrder(Payment p) {
        return gateway.create(p, "Formation au permis de conduire").flatMap(order -> settle(p, order));
    }

    @Override
    public Mono<Payment> payment(AuthenticatedUser user, UUID paymentId) {
        return transaction.execute(user, () -> load(paymentId))
                .flatMap(p -> access.readable(user, p.enrollmentId(), Permission.ENROLLMENT_READ)
                        .onErrorMap(DomainException.class, e -> DomainException.notFound("Paiement")).thenReturn(p))
                .flatMap(p -> !p.pending() ? Mono.just(p) : check(p).onErrorResume(error -> {
                    LOGGER.warn("Paiement {} non vérifié pour l'instant : {}", p.id(), error.getMessage());
                    return Mono.just(p);
                }));
    }

    @Override
    public Mono<Page<Payment>> payments(AuthenticatedUser user, UUID enrollmentId, int page, int size) {
        return access.readable(user, enrollmentId, Permission.ENROLLMENT_READ).flatMap(e -> transaction.execute(user,
                () -> payments.byEnrollment(enrollmentId, page, size)));
    }

    @Override
    public Mono<Page<Payment>> sitePayments(AuthenticatedUser user, UUID siteId, Payment.Status status,
            LocalDate from, LocalDate to, int page, int size) {
        return sites.require(user, siteId, Permission.ENROLLMENT_MANAGE).then(Mono.defer(() -> transaction.execute(
                user, () -> payments.bySite(siteId, status, startOf(from), to == null ? null : startOf(to.plusDays(1)),
                        page, size))));
    }

    private static Instant startOf(LocalDate day) {
        return day == null ? null : day.atStartOfDay(SlotFinder.ZONE).toInstant();
    }

    // ---------------------------------------------------------------- confirmation

    @Override
    public Mono<Void> notified(String orderId) {
        return transaction.execute(AuthenticatedUser.VISITOR, () -> payments.trackedByOrder(orderId))
                .flatMap(this::checkTracked);
    }

    @Override
    public Mono<Void> reconcile() {
        Instant now = clock.instant();
        return transaction.execute(AuthenticatedUser.VISITOR,
                        () -> payments.nextToCheck(now.minus(CHECK_INTERVAL), now.minus(LATE_CHECK_INTERVAL), now,
                                CHECK_BATCH))
                .flatMapMany(Flux::fromIterable)
                // Un paiement qui pose problème ne doit pas bloquer les autres.
                .concatMap(t -> checkTracked(t).onErrorResume(error -> {
                    LOGGER.warn("Paiement {} non vérifié : {}", t.paymentId(), error.getMessage());
                    return Mono.empty();
                })).then();
    }

    private Mono<Void> checkTracked(Tracked t) {
        return transaction.execute(AuthenticatedUser.system(t.organizationId()), () -> load(t.paymentId()))
                .filter(Payment::mayStillSucceed)
                .flatMap(this::check)
                .flatMap(p -> p.pending() && p.createdAt().isBefore(clock.instant().minus(ABANDONED_AFTER))
                        ? abandon(p) : Mono.just(p))
                .then();
    }

    private Mono<Payment> abandon(Payment p) {
        return finish(p, new Order(p.orderId(), Payment.Status.FAILED, null, null, null, null),
                "Aucune confirmation reçue en 24 heures.")
                .flatMap(done -> done.status() != Payment.Status.FAILED || done.orderId() == null ? Mono.just(done)
                        : transaction.execute(AuthenticatedUser.system(p.organizationId()), () -> payments.watchLate(
                                p.id(), clock.instant().plus(LATE_WATCH))).thenReturn(done));
    }

    private Mono<Payment> check(Payment p) {
        return p.orderId() == null ? placeOrder(p) : gateway.refresh(p.orderId()).flatMap(order -> settle(p, order));
    }

    private Mono<Payment> settle(Payment p, Order order) {
        return finish(p, order, "Paiement refusé ou annulé.");
    }

    /** Point de passage unique de toute confirmation. Rejouable : un paiement déjà affecté n'est plus modifié. */
    private Mono<Payment> finish(Payment p, Order order, String failure) {
        AuthenticatedUser system = AuthenticatedUser.system(p.organizationId());
        return locked(system, p, order, (e, known) -> switch (order.outcome()) {
            case PENDING -> payments.update(known);
            case SUCCEEDED -> succeed(system, e, known);
            case FAILED, UNALLOCATED -> fail(system, e, known, failure);
        })
                // Argent reçu mais impossible à affecter : tout est annulé, puis on garde la trace pour le gérant.
                .onErrorResume(DomainException.class, refusal -> order.outcome() != Payment.Status.SUCCEEDED
                        ? Mono.error(refusal)
                        : locked(system, p, order, (e, known) -> unallocated(system, known, refusal.getMessage())));
    }

    private Mono<Payment> locked(AuthenticatedUser system, Payment p, Order order,
            BiFunction<Enrollment, Payment, Mono<Payment>> action) {
        return transaction.execute(system, () -> enrollments.findForUpdate(p.enrollmentId())
                .flatMap(e -> payments.findForUpdate(p.id()).flatMap(current -> {
                    Payment known = current.withOrder(order.id(), order.providerReference(), order.redirectUrl());
                    boolean confirmed = order.outcome() == Payment.Status.SUCCEEDED;
                    if (confirmed && current.mayStillSucceed() && matches(known, order)) return action.apply(e, known);
                    if (!current.pending()) return Mono.just(current);
                    return confirmed ? payments.update(known) : action.apply(e, known);
                })));
    }

    private static boolean matches(Payment p, Order order) {
        boolean same = order.amount() != null && order.amount().compareTo(BigDecimal.valueOf(p.amount())) == 0
                && "XAF".equals(order.currency()) && order.id() != null && order.id().equals(p.orderId());
        if (!same) {
            LOGGER.error("Paiement {} : l'ordre Kernel {} annonce {} {} au lieu de {} XAF. Rien n'est activé.", p.id(),
                    order.id(), order.amount(), order.currency(), p.amount());
        }
        return same;
    }

    private Mono<Payment> succeed(AuthenticatedUser system, Enrollment e, Payment p) {
        Instant now = clock.instant();
        if (e.status() == EnrollmentStatus.TERMINATED) {
            return Mono.error(DomainException.conflict("ENROLLMENT_TERMINATED", "L'inscription a été annulée."));
        }
        return enrollments.installments(e.id())
                .filter(all -> all.stream().noneMatch(i -> i.id().equals(p.installmentId()) && i.paidAt() != null))
                .switchIfEmpty(Mono.error(() -> DomainException.conflict("INSTALLMENT_ALREADY_PAID",
                        "Cette échéance était déjà payée par un autre paiement.")))
                // Place rendue par un abandon : il faut la reprendre, ou renoncer à activer.
                .flatMap(all -> e.status() == EnrollmentStatus.SUBMITTED ? holdSeat(e) : Mono.<Void>empty())
                .then(Mono.defer(() -> payments.update(p.settle(Payment.Status.SUCCEEDED, null, now))))
                .flatMap(done -> audited(system, "SYSTEME", "PAYMENT_SUCCEEDED", p, done))
                .flatMap(done -> confirmed(done, now).then(Mono.defer(() -> settled(e, now))).thenReturn(done))
                .flatMap(done -> (e.status() == EnrollmentStatus.SUBMITTED ? activate(system, e, now)
                        : Mono.<Void>empty()).thenReturn(done));
    }

    /** Contexte 5 : PaiementConfirmé, l'argent est encaissé et affecté à son échéance. */
    private Mono<Void> confirmed(Payment p, Instant now) {
        return events.append(DomainEvent.of(DomainEvent.Type.PaiementConfirme, p.organizationId(), p.id(),
                java.util.Map.of("paymentId", p.id(), "enrollmentId", p.enrollmentId(), "installmentId",
                        p.installmentId(), "studentId", p.studentId(), "siteId", p.siteId(), "amount", p.amount(),
                        "currency", "XAF"), now));
    }

    /** Contexte 5 : CréanceSoldée. Les échéances sont relues, car le paiement vient de solder l'une d'elles. */
    private Mono<Void> settled(Enrollment e, Instant now) {
        return enrollments.installments(e.id()).map(Settlement::of).filter(Settlement::isSettled)
                .flatMap(s -> events.append(DomainEvent.of(DomainEvent.Type.CreanceSoldee, e.organizationId(), e.id(),
                        java.util.Map.of("enrollmentId", e.id(), "studentId", e.student().id(), "siteId", e.siteId(),
                                "amount", s.paid(), "currency", "XAF"), now)));
    }

    private Mono<Payment> unallocated(AuthenticatedUser system, Payment p, String reason) {
        LOGGER.warn("Paiement {} reçu mais non affecté : {}", p.id(), reason);
        return payments.update(p.settle(Payment.Status.UNALLOCATED, reason, clock.instant()))
                .flatMap(done -> audited(system, "SYSTEME", "PAYMENT_UNALLOCATED", p, done));
    }

    private Mono<Void> activate(AuthenticatedUser system, Enrollment e, Instant now) {
        return offers.findVersion(e.offerVersionId()).map(Offer::terms)
                .flatMap(terms -> enrollments.update(e.activate(now))
                        .flatMap(active -> credit(active, terms, now)
                                .then(Mono.defer(() -> audit.record(new AuditPort.Entry(system, "SYSTEME",
                                        e.organizationId(), "ENROLLMENT_ACTIVATED", "ENROLLMENT", e.id(), null, e,
                                        active))))
                                .then(Mono.defer(() -> validated(active, terms, now)))));
    }

    /** Contexte 4 : InscriptionValidée, l'élève peut commencer sa formation (§6 de la répartition). */
    private Mono<Void> validated(Enrollment e, OfferTerms terms, Instant now) {
        return events.append(DomainEvent.of(DomainEvent.Type.InscriptionValidee, e.organizationId(), e.id(),
                java.util.Map.of("enrollmentId", e.id(), "studentId", e.student().id(), "siteId", e.siteId(),
                        "licenceCategory", e.licenceCategory().name(), "theoryMinutes", terms.theoryMinutes(),
                        "practicalMinutes", terms.practicalMinutes()), now));
    }

    private Mono<Void> credit(Enrollment e, OfferTerms terms, Instant now) {
        return credit(e, Training.THEORY, terms.theoryMinutes(), now)
                .then(Mono.defer(() -> credit(e, Training.PRACTICE, terms.practicalMinutes(), now)));
    }

    private Mono<Void> credit(Enrollment e, Training training, int minutes, Instant now) {
        return minutes == 0 ? Mono.empty() : enrollments.record(e, new QuotaMovement(UUID.randomUUID(),
                QuotaMovement.Type.CREDIT, training, minutes, null, now));
    }

    private Mono<Payment> fail(AuthenticatedUser system, Enrollment e, Payment p, String reason) {
        return payments.update(p.settle(Payment.Status.FAILED, reason, clock.instant()))
                .flatMap(done -> audited(system, "SYSTEME", "PAYMENT_FAILED", p, done))
                .flatMap(done -> (e.status() == EnrollmentStatus.SUBMITTED && e.seatHeld()
                        ? enrollments.update(e.releaseSeat()).then(Mono.defer(() ->
                                offers.releaseSeat(e.offerVersionId())))
                        : Mono.<Void>empty()).thenReturn(done));
    }

    private Mono<Payment> load(UUID id) {
        return payments.find(id).switchIfEmpty(Mono.error(() -> DomainException.notFound("Paiement")));
    }

    private Mono<Payment> audited(AuthenticatedUser user, String role, String action, Payment before, Payment after) {
        return audit.record(new AuditPort.Entry(user, role, after.organizationId(), action, "PAYMENT", after.id(),
                null, before, after)).thenReturn(after);
    }
}
