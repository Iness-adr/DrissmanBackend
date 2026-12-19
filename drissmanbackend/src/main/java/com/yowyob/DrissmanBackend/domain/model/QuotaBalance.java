package com.yowyob.DrissmanBackend.domain.model;

import java.util.List;
import java.util.Map;

/**
 * Solde calculé, jamais stocké (RM-006). {@code remaining = purchased - deducted}. Les minutes déjà
 * planifiées restent dans ce solde mais ne peuvent pas être replanifiées : voir {@link #schedulable()}.
 */
public record QuotaBalance(int purchasedMinutes, int plannedMinutes, int completedMinutes, int cancelledMinutes,
        int deductedMinutes, int remainingMinutes) {

    public static QuotaBalance of(List<QuotaMovement> movements, QuotaMovement.Training training,
            Map<LessonStatus, Integer> lessonMinutes) {
        int credit = sum(movements, training, QuotaMovement.Type.CREDIT);
        int deducted = sum(movements, training, QuotaMovement.Type.DEBIT);
        return new QuotaBalance(credit,
                lessonMinutes.getOrDefault(LessonStatus.PLANNED, 0)
                        + lessonMinutes.getOrDefault(LessonStatus.IN_PROGRESS, 0),
                lessonMinutes.getOrDefault(LessonStatus.COMPLETED, 0),
                lessonMinutes.getOrDefault(LessonStatus.CANCELLED, 0)
                        + lessonMinutes.getOrDefault(LessonStatus.ABSENT, 0),
                deducted, credit - deducted);
    }

    private static int sum(List<QuotaMovement> movements, QuotaMovement.Training training, QuotaMovement.Type type) {
        return movements.stream().filter(m -> m.training() == training && m.type() == type)
                .mapToInt(QuotaMovement::minutes).sum();
    }

    public int schedulable() {
        return remainingMinutes - plannedMinutes;
    }

    public void requireSchedulable(int minutes) {
        if (schedulable() < minutes) {
            throw DomainException.rule("INSUFFICIENT_QUOTA", "Minutes disponibles : " + Math.max(0, schedulable())
                    + ", séance demandée : " + minutes + ".");
        }
    }
}
