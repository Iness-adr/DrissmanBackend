package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.util.UUID;

public record SampleItem(UUID id, UUID tenantId, String name, Instant createdAt) {
    public static SampleItem create(UUID tenantId, String name) {
        if (tenantId == null) throw new IllegalArgumentException("tenantId is required");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("name is required");
        return new SampleItem(UUID.randomUUID(), tenantId, name.trim(), Instant.now());
    }
}

