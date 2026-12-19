package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Registre des ressources matérielles du Kernel. */
public interface VehicleRegistryPort {

    /** Retrouve la ressource portant cette immatriculation sur ce site, ou la crée. Rejouable sans doublon. */
    Mono<UUID> findOrRegister(AuthenticatedUser user, UUID siteId, String registration, String name);
}
