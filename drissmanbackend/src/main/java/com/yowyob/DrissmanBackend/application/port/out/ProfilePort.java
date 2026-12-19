package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Compte et appartenances tenus par le Kernel. */
public interface ProfilePort {
    Mono<Profile> load(AuthenticatedUser user);

    Mono<Profile> update(AuthenticatedUser user, ProfileUpdate update);

    Mono<List<Membership>> memberships(AuthenticatedUser user);

    record Profile(UUID userId, String firstName, String lastName, String email, String phone) {
    }

    record ProfileUpdate(String firstName, String lastName, String phone) {
    }

    record Membership(UUID organizationId, String organizationName, String roleCode, String roleName,
            String scopeType, List<String> permissions) {
    }
}
