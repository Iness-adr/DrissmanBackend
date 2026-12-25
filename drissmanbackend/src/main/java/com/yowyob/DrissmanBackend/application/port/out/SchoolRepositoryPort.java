package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.School;
import com.yowyob.DrissmanBackend.domain.model.SchoolStatus;
import com.yowyob.DrissmanBackend.domain.model.Site;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

public interface SchoolRepositoryPort {
    Mono<List<UUID>> ownedBy(UUID userId);

    Mono<School> insert(School school);

    Mono<School> updateStatus(School school);

    Mono<School> find(UUID id);

    Mono<School> findForUpdate(UUID id);

    Mono<Page<School>> search(SchoolStatus status, int page, int size);

    Mono<Site> insert(Site site);

    Mono<Site> update(Site site);

    Mono<Site> findSite(UUID id);

    Mono<Page<Site>> sites(UUID organizationId, int page, int size);

    /** Sites actifs d'auto-écoles approuvées ; {@code now} décide quelles offres sont ouvertes. */
    Mono<Page<PublicSite>> publicSites(SiteSearch search, Instant now, int page, int size);

    /**
     * Critères nuls ignorés (DOM-03). Avec une fourchette de prix, seuls restent les sites ayant au moins une offre
     * ouverte dont le prix total s'y trouve (de la catégorie demandée, s'il y en a une).
     *
     * @param sort nul : par distance avec une position, sinon par nom
     */
    record SiteSearch(UUID siteId, UUID organizationId, Double latitude, Double longitude, Integer radiusMeters,
            String city, String district, LicenceCode licenceCategory, Long minPrice, Long maxPrice,
            SiteSort sort) {

        public static SiteSearch site(UUID siteId) {
            return new SiteSearch(siteId, null, null, null, null, null, null, null, null, null, null);
        }

        public static SiteSearch organization(UUID organizationId) {
            return new SiteSearch(null, organizationId, null, null, null, null, null, null, null, null, null);
        }
    }

    /**
     * Tri des résultats. DISTANCE sans position revient au tri par nom, sans bloquer la recherche (EF-VIS-001).
     * PRICE : du prix « à partir de » le plus bas au plus haut, les sites sans offre ouverte en dernier.
     */
    enum SiteSort { DISTANCE, PRICE }

    /** @param lowestPrice prix total en XAF de l'offre ouverte la moins chère retenue ; nul s'il n'y en a pas */
    record PublicSite(Site site, String organizationName, Integer distanceMeters, Long lowestPrice) {
    }
}
