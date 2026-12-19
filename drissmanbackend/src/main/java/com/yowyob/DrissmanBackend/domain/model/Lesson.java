package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Séance pratique et ses transitions.
 *
 * <pre>
 * PLANNED ──start──▶ IN_PROGRESS ──complete──▶ COMPLETED
 *    ├──cancel (gérant)────▶ CANCELLED
 *    └──no-show (moniteur)─▶ ABSENT
 * </pre>
 *
 * {@code absenceReportedAt} : l'élève a prévenu qu'il ne viendrait pas à ce créneau. Simple information : la
 * séance et les minutes ne changent pas, c'est le gérant qui décide d'annuler (EF-GER-010).
 *
 * Minutes : une séance réalisée ou une absence constatée consomme toute la séance ; une séance annulée par
 * le gérant n'en consomme aucune.
 *
 * Toute autre transition est refusée. L'objet est immuable : chaque transition rend une nouvelle valeur.
 */
public record Lesson(UUID id, UUID organizationId, UUID siteId, UUID enrollmentId, PersonRef student,
        PersonRef instructor, UUID vehicleId, String vehicleRegistration, TimeSlot slot, String meetingPoint,
        LessonStatus status, Instant startedAt, Instant completedAt, Instant absenceReportedAt,
        int version) {

    public static Lesson plan(Enrollment enrollment, PersonRef instructor, Vehicle vehicle, TimeSlot slot,
            String meetingPoint, Instant now) {
        enrollment.requireActive();
        vehicle.requireCompatible(enrollment.licenceCategory());
        requireFuture(slot, now);
        return new Lesson(UUID.randomUUID(), enrollment.organizationId(), enrollment.siteId(), enrollment.id(),
                enrollment.student(), instructor, vehicle.id(), vehicle.registration(), slot, meetingPoint.trim(),
                LessonStatus.PLANNED, null, null, null, 1);
    }

    public Lesson start(Instant at, Instant now) {
        require(LessonStatus.PLANNED);
        requirePast(at, now);
        return with(LessonStatus.IN_PROGRESS, at, null);
    }

    public Lesson complete(Instant at, Instant now) {
        require(LessonStatus.IN_PROGRESS);
        requirePast(at, now);
        if (at.isBefore(startedAt)) {
            throw DomainException.rule("COMPLETION_BEFORE_START", "La fin ne peut pas précéder le début de la séance.");
        }
        return with(LessonStatus.COMPLETED, startedAt, at);
    }

    /** Une absence ne se constate qu'à partir de l'heure prévue. */
    public Lesson declareNoShow(Instant at, Instant now) {
        require(LessonStatus.PLANNED);
        requirePast(at, now);
        if (at.isBefore(slot.startsAt())) {
            throw DomainException.rule("LESSON_NOT_STARTED_YET",
                    "L'absence ne peut être constatée qu'à partir de l'heure de la séance.");
        }
        return with(LessonStatus.ABSENT, null, null);
    }

    public Lesson cancel() {
        require(LessonStatus.PLANNED);
        return with(LessonStatus.CANCELLED, null, null);
    }

    public void requireReportable(Instant now) {
        if (status != LessonStatus.PLANNED) {
            throw DomainException.conflict("LESSON_NOT_PLANNED", "Cette séance n'est plus planifiée.");
        }
        if (!now.isBefore(slot.startsAt())) {
            throw DomainException.conflict("LESSON_ALREADY_STARTED", "L'heure de la séance est déjà passée.");
        }
    }

    public Lesson reschedule(PersonRef newInstructor, Vehicle vehicle, TimeSlot newSlot, Instant now) {
        require(LessonStatus.PLANNED);
        requireFuture(newSlot, now);
        return new Lesson(id, organizationId, siteId, enrollmentId, student, newInstructor, vehicle.id(),
                vehicle.registration(), newSlot, meetingPoint, status, null, null,
                newSlot.startsAt().equals(slot.startsAt()) ? absenceReportedAt : null, version + 1);
    }

    /** Minutes retirées à l'élève par cette séance. */
    public int consumedMinutes() {
        return status == LessonStatus.COMPLETED || status == LessonStatus.ABSENT ? slot.minutes() : 0;
    }

    private Lesson with(LessonStatus next, Instant started, Instant completed) {
        return new Lesson(id, organizationId, siteId, enrollmentId, student, instructor, vehicleId,
                vehicleRegistration, slot, meetingPoint, next, started, completed, absenceReportedAt,
                version + 1);
    }

    private void require(LessonStatus expected) {
        if (status != expected) throw invalidTransition();
    }

    private DomainException invalidTransition() {
        return DomainException.conflict("INVALID_STATUS_TRANSITION",
                "Action impossible pour une séance au statut " + status + ".");
    }

    private static void requireFuture(TimeSlot slot, Instant now) {
        if (!slot.startsAt().isAfter(now)) {
            throw DomainException.rule("SLOT_IN_PAST", "Une séance ne peut pas être planifiée dans le passé.");
        }
    }

    private static void requirePast(Instant at, Instant now) {
        if (at.isAfter(now)) {
            throw DomainException.rule("EVENT_IN_FUTURE", "L'heure déclarée est dans le futur.");
        }
    }
}
