package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.domain.model.Vehicle;
import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

public interface VehicleRepositoryPort {
    Mono<Vehicle> insert(Vehicle vehicle);

    Mono<Vehicle> update(Vehicle vehicle);

    Mono<Vehicle> find(UUID id);

    Mono<Boolean> registrationExists(UUID organizationId, String registration);

    Mono<List<Vehicle>> findBySite(UUID siteId);
}
