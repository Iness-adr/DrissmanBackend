package com.yowyob.DrissmanBackend.application.port.in;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.Offer;
import com.yowyob.DrissmanBackend.domain.model.OfferTerms;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Offres d'un site (EF-GER-003, EF-GER-004). */
public interface ManageOffersUseCase {
    Mono<Page<Offer>> offers(AuthenticatedUser user, UUID siteId, Offer.Status status, LicenceCode category, int page,
            int size);

    Mono<Offer> create(AuthenticatedUser user, UUID siteId, OfferTerms terms);

    Mono<Offer> offer(AuthenticatedUser user, UUID offerId);

    Mono<Offer> edit(AuthenticatedUser user, UUID offerId, int expectedVersion, OfferTerms terms);

    Mono<Offer> publish(AuthenticatedUser user, UUID offerId);

    Mono<Offer> withdraw(AuthenticatedUser user, UUID offerId, String reason);

    Mono<Page<Offer>> versions(AuthenticatedUser user, UUID offerId, int page, int size);

    Mono<Offer> createVersion(AuthenticatedUser user, UUID offerId, OfferTerms terms);
}
