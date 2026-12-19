package com.yowyob.DrissmanBackend.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Recherche des créneaux communs à un élève, un moniteur et un véhicule (EF-GER-008). Calcul pur. */
public final class SlotFinder {

    public static final ZoneId ZONE = ZoneId.of("Africa/Douala");
    private static final Duration STEP = Duration.ofMinutes(30);

    private SlotFinder() {
    }

    /**
     * @param busy  intervalles occupés (séances ou indisponibilités) par identifiant de ressource
     * @param limit nombre maximal de créneaux rendus
     */
    public static List<AvailableSlot> find(UUID studentId, Map<PersonRef, List<WeeklySlot>> instructors,
            List<UUID> vehicles, Map<UUID, List<TimeSlot>> busy, TimeSlot window, int minutes, int limit) {
        List<AvailableSlot> found = new ArrayList<>();
        Duration duration = Duration.ofMinutes(minutes);
        instructors.forEach((instructor, weekly) -> {
            LocalDate last = window.endsAt().atZone(ZONE).toLocalDate();
            for (LocalDate day = window.startsAt().atZone(ZONE).toLocalDate(); !day.isAfter(last);
                    day = day.plusDays(1)) {
                for (WeeklySlot range : weekly) {
                    if (range.day() != day.getDayOfWeek()) continue;
                    Instant close = day.atTime(range.endsAt()).atZone(ZONE).toInstant();
                    Instant start = day.atTime(range.startsAt()).atZone(ZONE).toInstant();
                    for (; !start.plus(duration).isAfter(close); start = start.plus(STEP)) {
                        TimeSlot slot = new TimeSlot(start, start.plus(duration));
                        if (start.isBefore(window.startsAt()) || slot.endsAt().isAfter(window.endsAt())) continue;
                        if (isBusy(studentId, slot, busy) || isBusy(instructor.id(), slot, busy)) continue;
                        vehicles.stream().filter(v -> !isBusy(v, slot, busy)).findFirst().ifPresent(v ->
                                found.add(new AvailableSlot(slot.startsAt(), slot.endsAt(), instructor, v)));
                    }
                }
            }
        });
        return found.stream().sorted(Comparator.comparing(AvailableSlot::startsAt)
                .thenComparing(s -> s.instructor().displayName())).limit(limit).toList();
    }

    private static boolean isBusy(UUID resource, TimeSlot slot, Map<UUID, List<TimeSlot>> busy) {
        return busy.getOrDefault(resource, List.of()).stream().anyMatch(slot::overlaps);
    }
}
