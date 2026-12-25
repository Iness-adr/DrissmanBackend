package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.domain.model.DocumentType;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.Offer;
import com.yowyob.DrissmanBackend.domain.model.Quote;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

public interface OfferRepositoryPort {
    Mono<Offer> insert(Offer offer);

    Mono<Offer> update(Offer offer);

    Mono<Offer> findVersion(UUID versionId);

    /** Dernière version, verrouillée jusqu'à la fin de la transaction. */
    Mono<Offer> findLatestForUpdate(UUID offerId);

    Mono<Offer> findLatest(UUID offerId);

    Mono<Page<Offer>> versions(UUID offerId, int page, int size);

    /** Dernière version de chaque offre du site. */
    Mono<Page<Offer>> bySite(UUID siteId, Offer.Status status, LicenceCode category, Instant now, int page, int size);

    /** Offres ouvertes à l'inscription : publiées, non expirées, non complètes, d'une auto-école approuvée. */
    Mono<Page<Offer>> open(UUID siteId, List<UUID> offerIds, LicenceCode category, Instant now, int page, int size);

    /** Prend une place ; faux si l'offre est complète. */
    Mono<Boolean> takeSeat(UUID versionId);

    Mono<Void> releaseSeat(UUID versionId);

    Mono<Quote> insert(Quote quote);

    Mono<Quote> findQuote(UUID id);

    /** Liste de base des pièces exigées, sans les ajouts de l'offre. */
    Mono<List<Requirement>> requirements(LicenceCode category, Instant now);

    /**
     * Conditions d'accès d'une catégorie de permis, versionnées (RM-003) : pièces exigées et âge minimum
     * (EF-VIS-004, valeurs fournies par l'équipe, voir la migration 005).
     *
     * @param minimumAge nul dans les versions antérieures à son introduction
     */
    record Requirement(LicenceCode licenceCategory, List<DocumentType> documents, int versionNumber,
            Instant effectiveFrom, Integer minimumAge) {
    }
}
