package com.yowyob.DrissmanBackend.domain.model;

import java.time.Duration;
import java.time.Instant;

/** Intervalle [startsAt, endsAt[ : la fin est exclue, deux créneaux peuvent donc se suivre. */
public record TimeSlot(Instant startsAt, Instant endsAt) {

    public TimeSlot {
        if (startsAt == null || endsAt == null || !startsAt.isBefore(endsAt)) {
            throw new DomainException(DomainException.Kind.INVALID, "INVALID_TIME_SLOT",
                    "Le début du créneau doit précéder sa fin.");
        }
        if (Duration.between(startsAt, endsAt).toSeconds() % 60 != 0) {
            throw new DomainException(DomainException.Kind.INVALID, "INVALID_TIME_SLOT",
                    "La durée du créneau doit être un nombre entier de minutes.");
        }
    }

    public boolean overlaps(TimeSlot other) {
        return startsAt.isBefore(other.endsAt) && other.startsAt.isBefore(endsAt);
    }

    public int minutes() {
        return Math.toIntExact(Duration.between(startsAt, endsAt).toMinutes());
    }
}
