package com.yowyob.DrissmanBackend.adapter.out.persistence;

import java.util.UUID;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import com.yowyob.DrissmanBackend.application.port.out.SampleItemRepositoryPort;
import com.yowyob.DrissmanBackend.domain.model.SampleItem;

@Repository
public class SampleItemRepositoryAdapter implements SampleItemRepositoryPort {
    private final SampleItemR2dbcRepository repository;

    public SampleItemRepositoryAdapter(SampleItemR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<SampleItem> save(SampleItem item) {
        return repository.save(toEntity(item)).map(this::toDomain);
    }

    @Override
    public Flux<SampleItem> findByTenantId(UUID tenantId) {
        return repository.findByTenantId(tenantId).map(this::toDomain);
    }

    private SampleItemEntity toEntity(SampleItem item) {
        return new SampleItemEntity(item.id(), item.tenantId(), item.name(), item.createdAt());
    }

    private SampleItem toDomain(SampleItemEntity entity) {
        return new SampleItem(entity.id(), entity.tenantId(), entity.name(), entity.createdAt());
    }
}

