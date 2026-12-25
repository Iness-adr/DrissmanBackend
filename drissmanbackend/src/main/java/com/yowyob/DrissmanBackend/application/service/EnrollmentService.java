package com.yowyob.DrissmanBackend.application.service;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.EnrollUseCase;
import com.yowyob.DrissmanBackend.application.port.out.AuditPort;
import com.yowyob.DrissmanBackend.application.port.out.EnrollmentPort;
import com.yowyob.DrissmanBackend.application.port.out.EventOutboxPort;
import com.yowyob.DrissmanBackend.domain.event.DomainEvent;
import java.util.Map;
import com.yowyob.DrissmanBackend.application.port.out.LessonRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.OfferRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.PaymentRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.ProfilePort;
import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.application.security.EnrollmentAccess;
import com.yowyob.DrissmanBackend.application.security.Permission;
import com.yowyob.DrissmanBackend.application.security.SiteAccess;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.DueInstallment;
import com.yowyob.DrissmanBackend.domain.model.Enrollment;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentStatus;
import com.yowyob.DrissmanBackend.domain.model.FileStatus;
import com.yowyob.DrissmanBackend.domain.model.Offer;
import com.yowyob.DrissmanBackend.domain.model.PersonRef;
import com.yowyob.DrissmanBackend.domain.model.Quote;
import com.yowyob.DrissmanBackend.domain.model.SlotFinder;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
public class EnrollmentService implements EnrollUseCase {

    private final SiteAccess access;
    private final EnrollmentAccess enrollmentAccess;
    private final TransactionPort transaction;
    private final IdempotencyGuard idempotency;
    private final OfferRepositoryPort offers;
    private final EnrollmentPort enrollments;
    private final PaymentRepositoryPort payments;
    private final LessonRepositoryPort lessons;
    private final InstructorRules instructors;
    private final ProfilePort profiles;
    private final AuditPort audit;
    private final EventOutboxPort events;
    private final Clock clock;

    public EnrollmentService(SiteAccess access, EnrollmentAccess enrollmentAccess, TransactionPort transaction,
            IdempotencyGuard idempotency, OfferRepositoryPort offers, EnrollmentPort enrollments,
            PaymentRepositoryPort payments, LessonRepositoryPort lessons, InstructorRules instructors,
            ProfilePort profiles, AuditPort audit, EventOutboxPort events, Clock clock) {
        this.access = access;
        this.enrollmentAccess = enrollmentAccess;
        this.transaction = transaction;
        this.idempotency = idempotency;
        this.offers = offers;
        this.enrollments = enrollments;
        this.payments = payments;
        this.lessons = lessons;
        this.instructors = instructors;
        this.profiles = profiles;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- devis et inscription

    @Override
    public Mono<QuotedOffer> quote(AuthenticatedUser user, UUID key, UUID offerId) {
        return transaction.execute(AuthenticatedUser.VISITOR, () -> offers.open(null, List.of(offerId), null,
                        clock.instant(), 0, 1))
                .flatMap(found -> Mono.justOrEmpty(found.items().stream().findFirst()))
                .switchIfEmpty(Mono.error(() -> DomainException.conflict("OFFER_NOT_AVAILABLE",
                        "Cette offre n'est pas disponible.")))
                .flatMap(offer -> transaction.execute(user, () -> idempotency.once(user.userId(), key,
                        List.of("quote", offerId), offers::findQuote, Quote::id, () -> offers.insert(new Quote(
                                UUID.randomUUID(), user.userId(), offer.versionId(), clock.instant())))))
                .flatMap(q -> quote(user, q.id()));
    }

    @Override
    public Mono<QuotedOffer> quote(AuthenticatedUser user, UUID quoteId) {
        return transaction.execute(user, () -> offers.findQuote(quoteId))
                .switchIfEmpty(Mono.error(() -> DomainException.notFound("Devis")))
                .flatMap(q -> offer(user, q.offerVersionId()).map(o -> new QuotedOffer(q, o)));
    }

    /** Une offre retirée n'est plus publique : on la lit au nom de son auto-école, dans un dossier déjà vérifié. */
    private Mono<Offer> offer(AuthenticatedUser user, UUID versionId) {
        return transaction.execute(user, () -> offers.findVersion(versionId))
                .switchIfEmpty(Mono.error(() -> DomainException.conflict("QUOTE_EXPIRED",
                        "L'offre de ce devis n'est plus disponible.")));
    }

    @Override
    public Mono<Enrollment> open(AuthenticatedUser user, UUID key, UUID quoteId) {
        return Mono.zip(quote(user, quoteId), profiles.load(user)).flatMap(data -> {
            Quote quote = data.getT1().quote();
            Offer offer = data.getT1().offer();
            Instant now = clock.instant();
            if (offer.statusAt(now) != Offer.Status.PUBLISHED) {
                return Mono.error(DomainException.conflict("QUOTE_EXPIRED", "Ce devis n'est plus valable."));
            }
            String name = Stream.of(data.getT2().firstName(), data.getT2().lastName())
                    .filter(s -> s != null && !s.isBlank()).collect(Collectors.joining(" "));
            if (name.isEmpty()) {
                return Mono.error(DomainException.rule("PROFILE_INCOMPLETE",
                        "Renseignez votre nom dans votre profil avant de vous inscrire."));
            }
            return transaction.execute(user, () -> idempotency.once(user.userId(), key, List.of("enrollment", quoteId),
                    this::load, Enrollment::id, () -> Mono.fromRunnable(() -> offer.requireAvailable(now))
                            .then(Mono.defer(() -> enrollments.insert(Enrollment.open(quote, offer,
                                    new PersonRef(user.userId(), name), now))))
                            .flatMap(e -> audited(user, "ELEVE", "ENROLLMENT_OPENED", null, null, e))));
        });
    }

    /** Accepter les conditions fige le contrat sur la version d'offre et calcule les dates d'échéance. */
    @Override
    public Mono<Enrollment> submit(AuthenticatedUser user, UUID key, UUID enrollmentId, String termsVersion) {
        return enrollmentAccess.own(user, enrollmentId)
                .flatMap(found -> transaction.execute(user.within(found.organizationId()), () -> idempotency.once(
                        user.userId(), key, List.of("submission", enrollmentId, termsVersion), this::load,
                        Enrollment::id, () -> Mono.zip(enrollments.findForUpdate(enrollmentId),
                                        offers.findVersion(found.offerVersionId()))
                                .flatMap(data -> {
                                    Instant now = clock.instant();
                                    Enrollment after = data.getT1().submit(termsVersion, now);
                                    data.getT2().requireAvailable(now);
                                    LocalDate today = LocalDate.ofInstant(now, SlotFinder.ZONE);
                                    return enrollments.update(after)
                                            .then(Mono.defer(() -> enrollments.insertInstallments(after,
                                                    data.getT2().terms().installments().stream().map(i ->
                                                            new DueInstallment(UUID.randomUUID(), i.rank(), i.amount(),
                                                                    today.plusDays(i.dueDaysAfterSubmission()), null))
                                                            .toList())))
                                            .then(Mono.defer(() -> audited(user, "ELEVE", "ENROLLMENT_SUBMITTED", null,
                                                    data.getT1(), after)))
                                            .flatMap(e -> contractSigned(e, data.getT2(), now));
                                }))));
    }

    /** Contexte 4 : ContratSigné, le contrat est figé sur cette version d'offre (RM-004, §6 de la répartition). */
    private Mono<Enrollment> contractSigned(Enrollment e, Offer offer, Instant now) {
        return events.append(DomainEvent.of(DomainEvent.Type.ContratSigne, e.organizationId(), e.id(), Map.of(
                "enrollmentId", e.id(), "studentId", e.student().id(), "siteId", e.siteId(), "offerId", offer.id(),
                "offerVersionId", e.offerVersionId(), "licenceCategory", e.licenceCategory().name(), "termsVersion",
                e.termsVersion(), "totalPrice", offer.terms().totalPrice(), "currency", "XAF"), now)).thenReturn(e);
    }

    // ---------------------------------------------------------------- consultation

    @Override
    public Mono<Enrollment> enrollment(AuthenticatedUser user, UUID enrollmentId) {
        return enrollmentAccess.readable(user, enrollmentId, Permission.ENROLLMENT_READ);
    }

    @Override
    public Mono<Page<Enrollment>> mine(AuthenticatedUser user, int page, int size) {
        return transaction.execute(user, () -> enrollments.search(user.userId(), null, null, null, page, size));
    }

    @Override
    public Mono<Page<Enrollment>> bySite(AuthenticatedUser user, UUID siteId, EnrollmentStatus status,
            FileStatus fileStatus, int page, int size) {
        return access.require(user, siteId, Permission.ENROLLMENT_READ).then(Mono.defer(() -> transaction.execute(user,
                () -> enrollments.search(null, siteId, status, fileStatus, page, size))));
    }

    @Override
    public Mono<Contract> contract(AuthenticatedUser user, UUID enrollmentId) {
        return enrollment(user, enrollmentId).flatMap(e -> {
            if (e.submittedAt() == null) return Mono.error(DomainException.notFound("Contrat"));
            return offer(user.within(e.organizationId()), e.offerVersionId()).map(o -> new Contract(e, o));
        });
    }

    @Override
    public Mono<Account> account(AuthenticatedUser user, UUID enrollmentId) {
        return enrollment(user, enrollmentId).flatMap(e -> transaction.execute(user,
                () -> enrollments.installments(enrollmentId)).map(all -> new Account(enrollmentId, all,
                        LocalDate.ofInstant(clock.instant(), SlotFinder.ZONE))));
    }

    // ---------------------------------------------------------------- gérant

    @Override
    public Mono<Enrollment> assignInstructor(AuthenticatedUser user, UUID enrollmentId, UUID instructorId) {
        return enrollmentAccess.managed(user, enrollmentId, Permission.ENROLLMENT_MANAGE)
                .flatMap(e -> instructors.at(user, e.siteId(), instructorId))
                .flatMap(instructor -> transaction.execute(user, () -> enrollments.findForUpdate(enrollmentId)
                        .flatMap(before -> instructors.requireQualified(before, instructorId)
                                .then(Mono.defer(() -> enrollments.update(before.withInstructor(instructor))))
                                .flatMap(after -> audited(user, "GERANT", "INSTRUCTOR_ASSIGNED", null, before,
                                        after)))));
    }

    @Override
    public Mono<Enrollment> terminate(AuthenticatedUser user, UUID enrollmentId, String reason) {
        return enrollmentAccess.managed(user, enrollmentId, Permission.ENROLLMENT_MANAGE)
                .flatMap(found -> transaction.execute(user, () -> enrollments.findForUpdate(enrollmentId)
                        .flatMap(before -> payments.hasPending(enrollmentId).flatMap(pending -> {
                            if (pending) {
                                return Mono.error(DomainException.conflict("PAYMENT_IN_PROGRESS",
                                        "Un paiement est en cours : attendez son résultat."));
                            }
                            return enrollments.update(before.terminate())
                                    .flatMap(after -> (before.seatHeld() ? offers.releaseSeat(after.offerVersionId())
                                            : Mono.<Void>empty())
                                            .then(Mono.defer(() -> lessons.cancelPlanned(enrollmentId)))
                                            .then(Mono.defer(() -> audited(user, "GERANT", "ENROLLMENT_TERMINATED",
                                                    reason, before, after))));
                        }))));
    }

    private Mono<Enrollment> load(UUID id) {
        return enrollments.find(id).switchIfEmpty(Mono.error(() -> DomainException.notFound("Inscription")));
    }

    private Mono<Enrollment> audited(AuthenticatedUser user, String role, String action, String reason,
            Enrollment before, Enrollment after) {
        return audit.record(new AuditPort.Entry(user, role, after.organizationId(), action, "ENROLLMENT", after.id(),
                reason, before, after)).thenReturn(after);
    }
}
