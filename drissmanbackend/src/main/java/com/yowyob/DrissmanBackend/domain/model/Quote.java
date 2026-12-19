package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Devis : il désigne une version d'offre, qui ne change plus. Il vaut jusqu'à la fin de l'offre. */
public record Quote(UUID id, UUID studentId, UUID offerVersionId, Instant createdAt) {
}
