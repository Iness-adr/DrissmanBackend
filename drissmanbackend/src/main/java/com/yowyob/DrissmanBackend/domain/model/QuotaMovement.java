package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Écriture du grand livre des minutes (RM-006). */
public record QuotaMovement(UUID id, Type type, Training training, int minutes, UUID lessonId, Instant createdAt) {

    public enum Type { CREDIT, DEBIT }

    public enum Training { THEORY, PRACTICE }

    public static QuotaMovement practice(Type type, int minutes, UUID lessonId, Instant now) {
        return new QuotaMovement(UUID.randomUUID(), type, Training.PRACTICE, minutes, lessonId, now);
    }
}
