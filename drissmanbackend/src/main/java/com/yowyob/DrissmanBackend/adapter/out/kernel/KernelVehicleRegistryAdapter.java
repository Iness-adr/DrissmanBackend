package com.yowyob.DrissmanBackend.adapter.out.kernel;

import com.yowyob.DrissmanBackend.adapter.out.kernel.AbstractKernelClient.KernelResponse;
import com.yowyob.DrissmanBackend.application.port.out.VehicleRegistryPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.Vehicle;
import java.util.List;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Component
public class KernelVehicleRegistryAdapter implements VehicleRegistryPort {

  private static final String PATH = "/api/organizations/{org}/resources";
  private static final String CATEGORY = "VEHICLE";
  private static final ParameterizedTypeReference<KernelResponse<Resource>> ONE = new ParameterizedTypeReference<>() { };
  private static final ParameterizedTypeReference<KernelResponse<List<Resource>>> MANY =
      new ParameterizedTypeReference<>() { };

  private final ResourceKernelClient resources;

  public KernelVehicleRegistryAdapter(ResourceKernelClient resources) {
    this.resources = resources;
  }

  @Override
  public Mono<UUID> findOrRegister(AuthenticatedUser user, UUID siteId, String registration, String name) {
    // Si une tentative précédente a créé la ressource sans finir côté DRISSMAN, on la réutilise.
    return resources.get(user, PATH + "?category={category}", MANY, user.organizationId(), CATEGORY)
        .flatMap(all -> Mono.justOrEmpty(all.stream()
            .filter(r -> siteId.equals(r.agencyId()) && sameVehicle(registration, r.serialNumber()))
            .map(Resource::id).findFirst()))
        .switchIfEmpty(Mono.defer(() -> resources.post(user, PATH,
            new NewResource(siteId, registration, name, CATEGORY, registration), ONE, user.organizationId())
            .map(Resource::id)));
  }

  private static boolean sameVehicle(String registration, String serialNumber) {
    return serialNumber != null && serialNumber.matches(".*[A-Za-z0-9].*")
        && registration.equals(Vehicle.normalizeRegistration(serialNumber));
  }

  record Resource(UUID id, UUID agencyId, String serialNumber) {
  }

  record NewResource(UUID agencyId, String resourceCode, String name, String category, String serialNumber) {
  }
}
