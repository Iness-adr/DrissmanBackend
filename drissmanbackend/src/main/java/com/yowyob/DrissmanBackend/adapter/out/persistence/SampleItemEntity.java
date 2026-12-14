package com.yowyob.DrissmanBackend.adapter.out.persistence;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("sample_items")
public record SampleItemEntity(@Id UUID id, UUID tenantId, String name, Instant createdAt) {
}

