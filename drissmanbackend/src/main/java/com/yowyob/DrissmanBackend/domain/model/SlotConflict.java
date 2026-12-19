package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.util.UUID;

public record SlotConflict(ResourceKind resource, UUID resourceId, Instant startsAt, Instant endsAt) {
}
