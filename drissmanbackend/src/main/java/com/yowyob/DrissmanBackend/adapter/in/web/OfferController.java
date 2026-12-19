package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.adapter.in.web.CatalogueViews.OfferInput;
import com.yowyob.DrissmanBackend.adapter.in.web.CatalogueViews.OfferView;
import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.ManageOffersUseCase;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.Offer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Clock;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1")
public class OfferController {

    private final ManageOffersUseCase offers;
    private final Clock clock;

    public OfferController(ManageOffersUseCase offers, Clock clock) {
        this.offers = offers;
        this.clock = clock;
    }

    @GetMapping("/sites/{siteId}/offers")
    public Mono<Page<OfferView>> bySite(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @RequestParam(required = false) Offer.Status status,
            @RequestParam(required = false) LicenceCode licenceCategory,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return offers.offers(user, siteId, status, licenceCategory, page, size).map(found -> found.map(this::view));
    }

    @PostMapping("/sites/{siteId}/offers")
    public Mono<ResponseEntity<OfferView>> create(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @Valid @RequestBody OfferInput body) {
        return offers.create(user, siteId, body.toTerms()).map(this::created);
    }

    @GetMapping("/offers/{offerId}")
    public Mono<ResponseEntity<OfferView>> offer(@CurrentUser AuthenticatedUser user, @PathVariable UUID offerId) {
        return offers.offer(user, offerId).map(this::ok);
    }

    @PutMapping("/offers/{offerId}")
    public Mono<ResponseEntity<OfferView>> edit(@CurrentUser AuthenticatedUser user, @PathVariable UUID offerId,
            @RequestHeader("If-Match") String ifMatch, @Valid @RequestBody OfferInput body) {
        return offers.edit(user, offerId, WebRequests.version(ifMatch), body.toTerms()).map(this::ok);
    }

    @PostMapping("/offers/{offerId}/publication")
    public Mono<ResponseEntity<OfferView>> publish(@CurrentUser AuthenticatedUser user, @PathVariable UUID offerId) {
        return offers.publish(user, offerId).map(this::ok);
    }

    @PostMapping("/offers/{offerId}/withdrawal")
    public Mono<ResponseEntity<OfferView>> withdraw(@CurrentUser AuthenticatedUser user, @PathVariable UUID offerId,
            @Valid @RequestBody LessonController.Reason body) {
        return offers.withdraw(user, offerId, body.reason()).map(this::ok);
    }

    @GetMapping("/offers/{offerId}/versions")
    public Mono<Page<OfferView>> versions(@CurrentUser AuthenticatedUser user, @PathVariable UUID offerId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return offers.versions(user, offerId, page, size).map(found -> found.map(this::view));
    }

    @PostMapping("/offers/{offerId}/versions")
    public Mono<ResponseEntity<OfferView>> createVersion(@CurrentUser AuthenticatedUser user,
            @PathVariable UUID offerId, @Valid @RequestBody OfferInput body) {
        return offers.createVersion(user, offerId, body.toTerms()).map(this::created);
    }

    private OfferView view(Offer offer) {
        return OfferView.of(offer, clock.instant());
    }

    private ResponseEntity<OfferView> ok(Offer offer) {
        return WebRequests.versioned(view(offer), offer.version());
    }

    private ResponseEntity<OfferView> created(Offer offer) {
        return ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + offer.version() + "\"").body(view(offer));
    }
}
