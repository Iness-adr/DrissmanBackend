package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Journal inaltérable (RM-002), écrit dans la même transaction que l'action. */
public interface AuditPort {
    Mono<Void> record(Entry entry);

    record Entry(AuthenticatedUser actor, String actorRole, UUID organizationId, String action, String resourceType,
            UUID resourceId, String reason, Object before, Object after) {
    }
}
