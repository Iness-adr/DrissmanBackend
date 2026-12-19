package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.Address;
import com.yowyob.DrissmanBackend.domain.model.School;
import com.yowyob.DrissmanBackend.domain.model.Site;
import com.yowyob.DrissmanBackend.domain.model.StaffRole;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Organisations, agences et collaborateurs, créés et gouvernés dans le Kernel. */
public interface OrganizationRegistryPort {

    /** @param code identifie la demande : la rejouer rend la même organisation */
    Mono<UUID> createOrganization(AuthenticatedUser user, String code, NewOrganization organization);

    Mono<Void> govern(AuthenticatedUser user, UUID organizationId, School.Decision decision, String reason);

    Mono<UUID> createAgency(AuthenticatedUser user, String code, NewAgency agency);

    Mono<Void> updateAgency(AuthenticatedUser user, Site site);

    /** @return l'affectation créée, en attente que la personne accepte */
    Mono<Invitation> invite(AuthenticatedUser user, UUID siteId, Invitee invitee);

    Mono<Void> revoke(AuthenticatedUser user, UUID membershipId);

    record NewOrganization(String legalName, String tradeName, String approvalNumber, String phone, String email) {
    }

    record NewAgency(String name, Address address, String phone, String email) {
    }

    record Invitee(String email, String firstName, String lastName, String phone, StaffRole role) {
    }

    record Invitation(UUID id, UUID siteId, String email, StaffRole role, String status) {
    }
}
