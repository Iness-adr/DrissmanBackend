package com.yowyob.DrissmanBackend.adapter.out.kernel;

import com.yowyob.DrissmanBackend.adapter.out.kernel.AbstractKernelClient.KernelResponse;
import com.yowyob.DrissmanBackend.application.port.out.SiteDirectoryPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Component
public class KernelSiteDirectoryAdapter implements SiteDirectoryPort {

  private static final ParameterizedTypeReference<KernelResponse<List<Agency>>> AGENCIES =
      new ParameterizedTypeReference<>() { };

  private final OrganizationKernelClient organizations;

  public KernelSiteDirectoryAdapter(OrganizationKernelClient organizations) {
    this.organizations = organizations;
  }

  @Override
  public Mono<Boolean> belongsToOrganization(AuthenticatedUser user, UUID siteId) {
    return organizations.get(user, "/{org}/agencies", AGENCIES, user.organizationId())
        .map(all -> all.stream().anyMatch(a -> siteId.equals(a.id())
            && (a.organizationId() == null || user.organizationId().equals(a.organizationId()))));
  }

  record Agency(UUID id, UUID organizationId) {
  }
}
