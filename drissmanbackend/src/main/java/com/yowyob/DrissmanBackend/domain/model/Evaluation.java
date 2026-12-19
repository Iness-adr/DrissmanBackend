package com.yowyob.DrissmanBackend.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Évaluation d'une séance sur trois axes : véhicule /5, circulation /8, créneau /7 (RM-011). */
public record Evaluation(UUID id, int versionNumber, UUID organizationId, UUID enrollmentId, UUID lessonId,
        UUID studentId, UUID instructorId, Marks marks, String observations, Instant evaluatedAt) {

    private static final BigDecimal PASS = new BigDecimal("12");

    public record Marks(BigDecimal vehicleKnowledge, BigDecimal traffic, BigDecimal parking) {
        public Marks {
            requireRange(vehicleKnowledge, 5);
            requireRange(traffic, 8);
            requireRange(parking, 7);
        }

        private static void requireRange(BigDecimal mark, int max) {
            if (mark.signum() < 0 || mark.compareTo(BigDecimal.valueOf(max)) > 0 || mark.stripTrailingZeros().scale() > 2) {
                throw new DomainException(DomainException.Kind.INVALID, "MARK_OUT_OF_RANGE",
                        "Note attendue entre 0 et " + max + ", avec deux décimales au plus.");
            }
        }

        public BigDecimal total() {
            return vehicleKnowledge.add(traffic).add(parking);
        }

        /** Au moins 12/20, sans note éliminatoire sur un axe. */
        public boolean thresholdsMet() {
            return total().compareTo(PASS) >= 0 && vehicleKnowledge.compareTo(new BigDecimal("2.5")) >= 0
                    && traffic.compareTo(new BigDecimal("4")) >= 0 && parking.compareTo(new BigDecimal("3.5")) >= 0;
        }
    }

    public static Evaluation of(Lesson lesson, Marks marks, String observations, Instant now) {
        if (lesson.status() != LessonStatus.COMPLETED) {
            throw DomainException.conflict("LESSON_NOT_COMPLETED", "Seule une séance terminée peut être évaluée.");
        }
        return new Evaluation(UUID.randomUUID(), 1, lesson.organizationId(), lesson.enrollmentId(), lesson.id(),
                lesson.student().id(), lesson.instructor().id(), marks, observations, now);
    }

    public Evaluation correct(Marks newMarks, String newObservations, Instant now) {
        return new Evaluation(id, versionNumber + 1, organizationId, enrollmentId, lessonId, studentId, instructorId,
                newMarks, newObservations, now);
    }
}
