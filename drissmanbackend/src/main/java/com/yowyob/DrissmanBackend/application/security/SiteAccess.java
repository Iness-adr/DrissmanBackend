package com.yowyob.DrissmanBackend.application.security;

import com.yowyob.DrissmanBackend.application.port.out.SiteDirectoryPort;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import java.util.UUID;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** Contrôle « permission × organisation × site » (RM-001). */
@Component
public class SiteAccess {

    private final SiteDirectoryPort sites;

    public SiteAccess(SiteDirectoryPort sites) {
        this.sites = sites;
    }

    public Mono<Void> require(AuthenticatedUser user, UUID siteId, Permission permission) {
        return check(user, siteId, permission).flatMap(ok -> ok ? Mono.<Void>empty()
                : Mono.error(DomainException.forbidden("Vous n'avez pas ce droit sur ce site.")));
    }

    public Mono<Boolean> check(AuthenticatedUser user, UUID siteId, Permission permission) {
        if (user.organizationId() == null || !user.has(permission)) return Mono.just(false);
        if (user.siteId() != null) return Mono.just(user.siteId().equals(siteId));
        // Rôle d'organisation : le Kernel confirme que le site en fait partie.
        return sites.belongsToOrganization(user, siteId);
    }

    public static void requireOrganization(AuthenticatedUser user, Permission permission) {
        if (user.organizationId() == null || !user.has(permission)) {
            throw DomainException.forbidden("Vous n'avez pas ce droit.");
        }
    }
}
