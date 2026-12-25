package com.yowyob.DrissmanBackend.application.service;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.BrowseCatalogueUseCase;
import com.yowyob.DrissmanBackend.application.port.out.OfferRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.OfferRepositoryPort.Requirement;
import com.yowyob.DrissmanBackend.application.port.out.SchoolRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.SchoolRepositoryPort.PublicSite;
import com.yowyob.DrissmanBackend.application.port.out.SchoolRepositoryPort.SiteSearch;
import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.DocumentType;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.Offer;
import com.yowyob.DrissmanBackend.domain.model.OfferTerms;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
public class CatalogueService implements BrowseCatalogueUseCase {

    private final TransactionPort transaction;
    private final SchoolRepositoryPort schools;
    private final OfferRepositoryPort offers;
    private final Clock clock;

    public CatalogueService(TransactionPort transaction, SchoolRepositoryPort schools, OfferRepositoryPort offers,
            Clock clock) {
        this.transaction = transaction;
        this.schools = schools;
        this.offers = offers;
        this.clock = clock;
    }

    /** Sans contexte, PostgreSQL ne montre que les lignes publiques. */
    private <T> Mono<T> read(Supplier<Mono<T>> work) {
        return transaction.execute(AuthenticatedUser.VISITOR, work);
    }

    @Override
    public Mono<Page<PublicSite>> sites(SiteSearch search, int page, int size) {
        if (search.minPrice() != null && search.maxPrice() != null && search.minPrice() > search.maxPrice()) {
            return Mono.error(new DomainException(DomainException.Kind.INVALID, "INVALID_PRICE_RANGE",
                    "Le prix minimum doit être inférieur ou égal au prix maximum."));
        }
        return read(() -> schools.publicSites(search, clock.instant(), page, size));
    }

    @Override
    public Mono<PublicSite> site(UUID siteId) {
        return read(() -> schools.publicSites(SiteSearch.site(siteId), clock.instant(), 0, 1))
                .flatMap(found -> Mono.justOrEmpty(found.items().stream().findFirst()))
                .switchIfEmpty(Mono.error(() -> DomainException.notFound("Site")));
    }

    @Override
    public Mono<Page<OpenOffer>> offers(UUID siteId, LicenceCode category, int page, int size) {
        return site(siteId).then(Mono.defer(() -> open(siteId, null, category, page, size)));
    }

    @Override
    public Mono<OpenOffer> offer(UUID offerId) {
        return compare(List.of(offerId)).map(List::getFirst);
    }

    @Override
    public Mono<List<OpenOffer>> compare(List<UUID> offerIds) {
        List<UUID> wanted = offerIds.stream().distinct().toList();
        return open(null, wanted, null, 0, wanted.size()).map(Page::items)
                .flatMap(found -> found.size() == wanted.size()
                        // Dans l'ordre demandé par le visiteur.
                        ? Mono.just(wanted.stream().flatMap(id -> found.stream().filter(o -> o.offer().id()
                                .equals(id))).toList())
                        : Mono.error(DomainException.notFound("Offre")));
    }

    private Mono<Page<OpenOffer>> open(UUID siteId, List<UUID> offerIds, LicenceCode category, int page, int size) {
        return read(() -> Mono.zip(offers.open(siteId, offerIds, category, clock.instant(), page, size),
                        offers.requirements(null, clock.instant())))
                .map(data -> data.getT1().map(o -> new OpenOffer(o, required(o.terms(), data.getT2()),
                        minimumAge(o.terms().licenceCategory(), data.getT2()))));
    }

    /** EF-VIS-004 : âge légal minimum de la catégorie, d'après la version en vigueur du référentiel. */
    static Integer minimumAge(LicenceCode category, List<Requirement> base) {
        return base.stream().filter(r -> r.licenceCategory() == category).map(Requirement::minimumAge)
                .filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    @Override
    public Mono<List<Requirement>> documentRequirements(LicenceCode category) {
        return read(() -> offers.requirements(category, clock.instant()));
    }

    static List<DocumentType> required(OfferTerms terms, List<Requirement> base) {
        return Stream.concat(base.stream().filter(r -> r.licenceCategory() == terms.licenceCategory())
                .flatMap(r -> r.documents().stream()), terms.additionalDocuments().stream()).distinct().toList();
    }
}
