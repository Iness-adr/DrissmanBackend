package com.yowyob.DrissmanBackend.adapter.out.persistence;

import java.util.UUID;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

public interface SampleItemR2dbcRepository extends ReactiveCrudRepository<SampleItemEntity, UUID> {
    Flux<SampleItemEntity> findByTenantId(UUID tenantId);
}

