package com.yowyob.DrissmanBackend.application.port.in;

import java.util.UUID;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import com.yowyob.DrissmanBackend.domain.model.SampleItem;

public interface ManageSampleItemsUseCase {
    Mono<SampleItem> create(CreateSampleItemCommand command);
    Flux<SampleItem> listByTenant(UUID tenantId);
}

