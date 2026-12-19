package com.yowyob.DrissmanBackend.application.port.in;

import com.yowyob.DrissmanBackend.application.port.out.ProfilePort.Membership;
import com.yowyob.DrissmanBackend.application.port.out.ProfilePort.Profile;
import com.yowyob.DrissmanBackend.application.port.out.ProfilePort.ProfileUpdate;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Contexte et profil de l'utilisateur connecté, tenus par le Kernel (EF-ELV-001, EF-MON-001). */
public interface ManageAccountUseCase {
    Mono<Context> context(AuthenticatedUser user);

    Mono<Profile> profile(AuthenticatedUser user);

    Mono<Profile> update(AuthenticatedUser user, ProfileUpdate update);

    record Context(UUID userId, String displayName, UUID organizationId, UUID siteId, Set<String> permissions,
            List<Membership> memberships) {
    }
}
