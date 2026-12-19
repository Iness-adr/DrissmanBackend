package com.yowyob.DrissmanBackend.domain.model;

import java.time.DayOfWeek;
import java.time.LocalTime;

/** Plage hebdomadaire d'un moniteur, en heure locale du Cameroun. */
public record WeeklySlot(DayOfWeek day, LocalTime startsAt, LocalTime endsAt) {

    public WeeklySlot {
        if (day == null || startsAt == null || endsAt == null || !startsAt.isBefore(endsAt)) {
            throw new DomainException(DomainException.Kind.INVALID, "INVALID_TIME_SLOT",
                    "Le début de la plage doit précéder sa fin.");
        }
    }
}
