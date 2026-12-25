package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.adapter.in.web.CatalogueViews.PublicOfferView;
import com.yowyob.DrissmanBackend.adapter.in.web.CatalogueViews.PublicSiteSummaryView;
import com.yowyob.DrissmanBackend.adapter.in.web.CatalogueViews.PublicSiteView;
import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.BrowseCatalogueUseCase;
import com.yowyob.DrissmanBackend.application.port.out.OfferRepositoryPort.Requirement;
import com.yowyob.DrissmanBackend.application.port.out.SchoolRepositoryPort.SiteSearch;
import com.yowyob.DrissmanBackend.application.port.out.SchoolRepositoryPort.SiteSort;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** Vitrine. Les chemins {@code /public} sont ouverts sans jeton. */
@RestController
@RequestMapping("/api/v1")
public class CatalogueController {

    private final BrowseCatalogueUseCase catalogue;

    public CatalogueController(BrowseCatalogueUseCase catalogue) {
        this.catalogue = catalogue;
    }

    @GetMapping("/public/sites")
    public Mono<Page<PublicSiteSummaryView>> search(
            @RequestParam(required = false) @Min(-90) @Max(90) Double latitude,
            @RequestParam(required = false) @Min(-180) @Max(180) Double longitude,
            @RequestParam(defaultValue = "10000") @Min(1) @Max(500_000) int radiusMeters,
            @RequestParam(required = false) @Size(max = 100) String city,
            @RequestParam(required = false) @Size(max = 100) String district,
            @RequestParam(required = false) LicenceCode licenceCategory,
            @RequestParam(required = false) @Min(0) @Max(1_000_000_000L) Long minPrice,
            @RequestParam(required = false) @Min(0) @Max(1_000_000_000L) Long maxPrice,
            @RequestParam(required = false) SiteSort sort,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        if ((latitude == null) != (longitude == null)) {
            return Mono.error(new DomainException(DomainException.Kind.INVALID, "INCOMPLETE_POSITION",
                    "Fournissez latitude et longitude ensemble."));
        }
        return catalogue.sites(new SiteSearch(null, null, latitude, longitude, radiusMeters, blankToNull(city),
                blankToNull(district), licenceCategory, minPrice, maxPrice, sort), page, size)
                .map(found -> found.map(PublicSiteSummaryView::of));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    @GetMapping("/public/organizations/{organizationId}/sites")
    public Mono<Page<PublicSiteSummaryView>> bySchool(@PathVariable UUID organizationId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return catalogue.sites(SiteSearch.organization(organizationId), page, size)
                .map(found -> found.map(PublicSiteSummaryView::of));
    }

    @GetMapping("/public/sites/{siteId}")
    public Mono<PublicSiteView> site(@PathVariable UUID siteId) {
        return catalogue.site(siteId).map(PublicSiteView::of);
    }

    @GetMapping("/public/sites/{siteId}/offers")
    public Mono<Page<PublicOfferView>> offers(@PathVariable UUID siteId,
            @RequestParam(required = false) LicenceCode licenceCategory,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return catalogue.offers(siteId, licenceCategory, page, size).map(found -> found.map(PublicOfferView::of));
    }

    @GetMapping("/public/offers/{offerId}")
    public Mono<PublicOfferView> offer(@PathVariable UUID offerId) {
        return catalogue.offer(offerId).map(PublicOfferView::of);
    }

    @GetMapping("/public/offer-comparisons")
    public Mono<List<PublicOfferView>> compare(@RequestParam @Size(min = 1, max = 5) List<UUID> offerIds) {
        return catalogue.compare(offerIds).map(found -> found.stream().map(PublicOfferView::of).toList());
    }

    @GetMapping("/document-requirements")
    public Mono<List<Requirement>> documentRequirements(@RequestParam(required = false) LicenceCode licenceCategory) {
        return catalogue.documentRequirements(licenceCategory);
    }
}
