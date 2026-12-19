package com.yowyob.DrissmanBackend.application.port.in;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.out.OrganizationRegistryPort.Invitation;
import com.yowyob.DrissmanBackend.application.port.out.OrganizationRegistryPort.Invitee;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.Address;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.OpeningHours;
import com.yowyob.DrissmanBackend.domain.model.School;
import com.yowyob.DrissmanBackend.domain.model.SchoolStatus;
import com.yowyob.DrissmanBackend.domain.model.Site;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Auto-écoles, sites et collaborateurs (EF-SG-001 à 003, EF-SADM-002 et 003, EF-GER-001). */
public interface ManageSchoolsUseCase {
    Mono<School> register(AuthenticatedUser user, UUID idempotencyKey, NewSchool command);

    Mono<School> school(AuthenticatedUser user, UUID organizationId);

    Mono<Page<School>> schoolsToReview(AuthenticatedUser user, SchoolStatus status, int page, int size);

    Mono<School> decide(AuthenticatedUser user, UUID organizationId, School.Decision decision, String reason);

    Mono<Site> createSite(AuthenticatedUser user, UUID idempotencyKey, UUID organizationId, SiteDetails details);

    Mono<Page<Site>> sites(AuthenticatedUser user, UUID organizationId, int page, int size);

    Mono<Site> site(AuthenticatedUser user, UUID siteId);

    /** Un champ nul de {@code changes} garde sa valeur actuelle. */
    Mono<Site> updateSite(AuthenticatedUser user, UUID siteId, int expectedVersion, SiteDetails changes);

    Mono<Invitation> invite(AuthenticatedUser user, UUID siteId, Invitee invitee);

    Mono<Void> revoke(AuthenticatedUser user, UUID membershipId, String reason);

    record NewSchool(String legalName, String tradeName, String approvalNumber, Address address, String phone,
            String email) {
    }

    record SiteDetails(String name, Address address, String phone, String email, List<OpeningHours> openingHours,
            Set<LicenceCode> licenceCategories) {
    }
}
