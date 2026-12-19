package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

final class Fixtures {

    static final Instant NOW = Instant.parse("2026-03-02T08:00:00Z");
    static final Instant START = Instant.parse("2026-03-05T09:00:00Z");
    static final TimeSlot SLOT = new TimeSlot(START, START.plusSeconds(3600));
    static final PersonRef INSTRUCTOR = new PersonRef(UUID.randomUUID(), "Moniteur Test");

    private Fixtures() {
    }

    static Enrollment enrollment(String status) {
        return new Enrollment(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null,
                new PersonRef(UUID.randomUUID(), "Élève Test"), LicenceCode.B, EnrollmentStatus.valueOf(status),
                FileStatus.PENDING, null, null, false, null, NOW, null, null);
    }

    static Vehicle vehicle(LicenceCode... categories) {
        return new Vehicle(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "LT123AB", null, null,
                Set.of(categories), 1);
    }

    static Lesson planned() {
        return Lesson.plan(enrollment("ACTIVE"), INSTRUCTOR, vehicle(LicenceCode.B), SLOT, "Agence", NOW);
    }
}
