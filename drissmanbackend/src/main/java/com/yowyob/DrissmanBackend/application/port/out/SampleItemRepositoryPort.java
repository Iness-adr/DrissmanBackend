package com.yowyob.DrissmanBackend.application.port.out;

import java.util.UUID;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import com.yowyob.DrissmanBackend.domain.model.SampleItem;

public interface SampleItemRepositoryPort {
    Mono<SampleItem> save(SampleItem item);
    Flux<SampleItem> findByTenantId(UUID tenantId);
}

