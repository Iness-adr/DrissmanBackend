package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.School;
import com.yowyob.DrissmanBackend.domain.model.SchoolStatus;
import com.yowyob.DrissmanBackend.domain.model.Site;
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

    /** Sites actifs d'auto-écoles approuvées. */
    Mono<Page<PublicSite>> publicSites(SiteSearch search, int page, int size);

    /** Critères nuls ignorés. Avec une position, les sites sont triés par distance. */
    record SiteSearch(UUID siteId, UUID organizationId, Double latitude, Double longitude, Integer radiusMeters,
            String city, String district, LicenceCode licenceCategory) {
    }

    record PublicSite(Site site, String organizationName, Integer distanceMeters) {
    }
}
