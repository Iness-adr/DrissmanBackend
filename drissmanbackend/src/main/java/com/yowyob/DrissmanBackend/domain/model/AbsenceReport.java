package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Signalement d'absence par l'élève ou le moniteur : une simple information. Il ne change ni la séance ni
 * les minutes ; il permet au gérant, seul à décider, d'annuler ou de replanifier (EF-GER-010).
 *
 * @param lessonStartsAt heure de la séance au moment du signalement : si la séance est déplacée ensuite,
 *                       ce signalement ne concerne plus le nouveau créneau
 */
public record AbsenceReport(UUID id, UUID organizationId, UUID siteId, UUID lessonId, Instant lessonStartsAt,
        UUID studentId, UUID reportedBy, String reason, Instant reportedAt) {

    public static AbsenceReport of(Lesson lesson, UUID reporter, String reason, Instant now) {
        lesson.requireReportable(now);
        return new AbsenceReport(UUID.randomUUID(), lesson.organizationId(), lesson.siteId(), lesson.id(),
                lesson.slot().startsAt(), lesson.student().id(), reporter, reason.trim(), now);
    }
}
