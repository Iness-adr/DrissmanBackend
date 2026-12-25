package com.yowyob.DrissmanBackend.application.service;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.ManageOffersUseCase;
import com.yowyob.DrissmanBackend.application.port.out.AuditPort;
import com.yowyob.DrissmanBackend.application.port.out.EventOutboxPort;
import com.yowyob.DrissmanBackend.domain.event.DomainEvent;
import java.util.HashMap;
import java.util.Map;
import com.yowyob.DrissmanBackend.application.port.out.OfferRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.SchoolRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.application.security.Permission;
import com.yowyob.DrissmanBackend.application.security.SiteAccess;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.Offer;
import com.yowyob.DrissmanBackend.domain.model.OfferTerms;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.function.BiFunction;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
public class OfferService implements ManageOffersUseCase {

    private final SiteAccess access;
    private final TransactionPort transaction;
    private final OfferRepositoryPort offers;
    private final SchoolRepositoryPort schools;
    private final AuditPort audit;
    private final EventOutboxPort events;
    private final Clock clock;

    public OfferService(SiteAccess access, TransactionPort transaction, OfferRepositoryPort offers,
            SchoolRepositoryPort schools, AuditPort audit, EventOutboxPort events, Clock clock) {
        this.access = access;
        this.transaction = transaction;
        this.offers = offers;
        this.schools = schools;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public Mono<Page<Offer>> offers(AuthenticatedUser user, UUID siteId, Offer.Status status, LicenceCode category,
            int page, int size) {
        return access.require(user, siteId, Permission.ENROLLMENT_READ).then(Mono.defer(() -> transaction.execute(user,
                () -> offers.bySite(siteId, status, category, clock.instant(), page, size))));
    }

    @Override
    public Mono<Offer> create(AuthenticatedUser user, UUID siteId, OfferTerms terms) {
        return access.require(user, siteId, Permission.OFFER_MANAGE).then(Mono.defer(() -> transaction.execute(user,
                () -> requireTaught(siteId, terms).then(Mono.defer(() -> offers.insert(Offer.draft(
                        user.organizationId(), siteId, null, terms, clock.instant()))))
                        .flatMap(o -> audited(user, "OFFER_CREATED", null, null, o)))));
    }

    private Mono<Void> requireTaught(UUID siteId, OfferTerms terms) {
        return schools.findSite(siteId).switchIfEmpty(Mono.error(() -> DomainException.notFound("Site")))
                .flatMap(site -> site.licenceCategories().contains(terms.licenceCategory()) ? Mono.empty()
                        : Mono.error(DomainException.rule("LICENCE_CATEGORY_NOT_TAUGHT",
                                "Ce site ne prépare pas au permis " + terms.licenceCategory() + ".")));
    }

    @Override
    public Mono<Offer> offer(AuthenticatedUser user, UUID offerId) {
        return readable(user, offerId);
    }

    @Override
    public Mono<Page<Offer>> versions(AuthenticatedUser user, UUID offerId, int page, int size) {
        return readable(user, offerId).flatMap(o -> transaction.execute(user,
                () -> offers.versions(offerId, page, size)));
    }

    private Mono<Offer> readable(AuthenticatedUser user, UUID offerId) {
        return transaction.execute(user, () -> offers.findLatest(offerId))
                .filterWhen(o -> access.check(user, o.siteId(), Permission.ENROLLMENT_READ))
                .switchIfEmpty(Mono.error(() -> DomainException.notFound("Offre")));
    }

    @Override
    public Mono<Offer> edit(AuthenticatedUser user, UUID offerId, int expectedVersion, OfferTerms terms) {
        return change(user, offerId, "OFFER_UPDATED", null, (o, now) -> {
            if (o.version() != expectedVersion) throw LessonService.staleVersion();
            return o.edit(terms);
        }, terms, null);
    }

    @Override
    public Mono<Offer> publish(AuthenticatedUser user, UUID offerId) {
        return change(user, offerId, "OFFER_PUBLISHED", null, Offer::publish, null, DomainEvent.Type.OffrePubliee);
    }

    @Override
    public Mono<Offer> withdraw(AuthenticatedUser user, UUID offerId, String reason) {
        return change(user, offerId, "OFFER_WITHDRAWN", reason, Offer::withdraw, null,
                DomainEvent.Type.OffreDesactivee);
    }

    /** @param event événement à émettre dans la même transaction ; nul pour une modification de brouillon */
    private Mono<Offer> change(AuthenticatedUser user, UUID offerId, String action, String reason,
            BiFunction<Offer, Instant, Offer> change, OfferTerms newTerms, DomainEvent.Type event) {
        return manageable(user, offerId).flatMap(found -> transaction.execute(user,
                () -> offers.findLatestForUpdate(offerId).flatMap(before -> (newTerms == null ? Mono.<Void>empty()
                                : requireTaught(before.siteId(), newTerms))
                        .then(Mono.fromSupplier(() -> change.apply(before, clock.instant())))
                        .flatMap(offers::update)
                        .flatMap(after -> audited(user, action, reason, before, after))
                        .flatMap(after -> event == null ? Mono.just(after) : emitted(event, after, reason)))));
    }

    /** Contexte 3 : OffrePubliée, VersionOffreCréée, OffreDésactivée (§6 du document de répartition). */
    private Mono<Offer> emitted(DomainEvent.Type type, Offer o, String reason) {
        Map<String, Object> data = new HashMap<>(Map.of("offerId", o.id(), "offerVersionId", o.versionId(),
                "versionNumber", o.versionNumber(), "siteId", o.siteId(), "licenceCategory",
                o.terms().licenceCategory().name(), "totalPrice", o.terms().totalPrice(), "currency", "XAF"));
        if (reason != null) data.put("reason", reason);
        return events.append(DomainEvent.of(type, o.organizationId(), o.id(), data, clock.instant())).thenReturn(o);
    }

    @Override
    public Mono<Offer> createVersion(AuthenticatedUser user, UUID offerId, OfferTerms terms) {
        return manageable(user, offerId).flatMap(found -> transaction.execute(user,
                () -> offers.findLatestForUpdate(offerId).flatMap(before -> {
                    Instant now = clock.instant();
                    before.requireReplaceable(now);
                    Offer expired = before.expire(now);
                    return requireTaught(before.siteId(), terms)
                            .then(Mono.defer(() -> expired == before ? Mono.just(before) : offers.update(expired)))
                            .then(Mono.defer(() -> offers.insert(Offer.draft(before.organizationId(), before.siteId(),
                                    before, terms, now))))
                            .flatMap(after -> audited(user, "OFFER_VERSION_CREATED", null, before, after))
                            .flatMap(after -> emitted(DomainEvent.Type.VersionOffreCreee, after, null));
                })));
    }

    private Mono<Offer> manageable(AuthenticatedUser user, UUID offerId) {
        return transaction.execute(user, () -> offers.findLatest(offerId))
                // Une offre publiée par une autre auto-école est visible en vitrine, mais pas ici.
                .filter(o -> o.organizationId().equals(user.organizationId()))
                .switchIfEmpty(Mono.error(() -> DomainException.notFound("Offre")))
                .flatMap(o -> access.require(user, o.siteId(), Permission.OFFER_MANAGE).thenReturn(o));
    }

    private Mono<Offer> audited(AuthenticatedUser user, String action, String reason, Offer before, Offer after) {
        return audit.record(new AuditPort.Entry(user, "GERANT", after.organizationId(), action, "OFFER", after.id(),
                reason, before, after)).thenReturn(after);
    }
}
