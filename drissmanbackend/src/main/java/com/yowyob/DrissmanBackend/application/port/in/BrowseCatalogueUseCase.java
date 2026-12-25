package com.yowyob.DrissmanBackend.application.port.in;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.out.OfferRepositoryPort.Requirement;
import com.yowyob.DrissmanBackend.application.port.out.SchoolRepositoryPort.PublicSite;
import com.yowyob.DrissmanBackend.application.port.out.SchoolRepositoryPort.SiteSearch;
import com.yowyob.DrissmanBackend.domain.model.DocumentType;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.Offer;
import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Vitrine ouverte à tous, sans jeton (EF-VIS-001 à 006). */
public interface BrowseCatalogueUseCase {
    Mono<Page<PublicSite>> sites(SiteSearch search, int page, int size);

    Mono<PublicSite> site(UUID siteId);

    Mono<Page<OpenOffer>> offers(UUID siteId, LicenceCode category, int page, int size);

    Mono<OpenOffer> offer(UUID offerId);

    Mono<List<OpenOffer>> compare(List<UUID> offerIds);

    Mono<List<Requirement>> documentRequirements(LicenceCode category);

    /**
     * @param requiredDocuments liste de base du permis, complétée par celle de l'offre
     * @param minimumAge        âge légal minimum de la catégorie (EF-VIS-004) ; nul s'il n'est pas renseigné
     */
    record OpenOffer(Offer offer, List<DocumentType> requiredDocuments, Integer minimumAge) {
    }
}
