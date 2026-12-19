package com.yowyob.DrissmanBackend.domain.model;

import java.util.UUID;

/** Congé, maladie ou maintenance : bloque toute planification sur l'intervalle (RM-007). */
public record Unavailability(UUID id, UUID organizationId, ResourceKind resourceType, UUID resourceId, TimeSlot slot,
        String reason) {
}
