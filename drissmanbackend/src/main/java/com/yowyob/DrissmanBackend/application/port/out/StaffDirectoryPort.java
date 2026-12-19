package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Personnel tenu par le Kernel. */
public interface StaffDirectoryPort {

    /** Membres actifs de l'organisation de l'utilisateur, une entrée par affectation. */
    Mono<List<StaffMember>> activeMembers(AuthenticatedUser user);

    /** @param siteId nul si l'affectation couvre toute l'organisation */
    record StaffMember(UUID membershipId, UUID userId, String displayName, UUID siteId, String roleName) {
        public boolean worksAt(UUID site) {
            return siteId == null || siteId.equals(site);
        }
    }
}
