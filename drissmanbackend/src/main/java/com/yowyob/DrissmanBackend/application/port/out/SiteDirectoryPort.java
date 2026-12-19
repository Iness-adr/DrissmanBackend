package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Sites (agences) tenus par le Kernel. */
public interface SiteDirectoryPort {
    Mono<Boolean> belongsToOrganization(AuthenticatedUser user, UUID siteId);
}
