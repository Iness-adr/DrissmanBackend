package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.util.UUID;

public record AvailableSlot(Instant startsAt, Instant endsAt, PersonRef instructor, UUID vehicleId) {
}
