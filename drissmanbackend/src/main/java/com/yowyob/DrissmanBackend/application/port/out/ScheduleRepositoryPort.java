package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.SlotConflict;
import com.yowyob.DrissmanBackend.domain.model.TimeSlot;
import com.yowyob.DrissmanBackend.domain.model.Unavailability;
import com.yowyob.DrissmanBackend.domain.model.WeeklySlot;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Occupation, indisponibilités, plages et habilitations. */
public interface ScheduleRepositoryPort {
    /** Sérialise les planifications qui touchent ces ressources, jusqu'à la fin de la transaction. */
    Mono<Void> lock(Collection<UUID> resourceIds);

    /** Séances confirmées et indisponibilités qui chevauchent le créneau. */
    Mono<List<SlotConflict>> conflicts(UUID studentId, UUID instructorId, UUID vehicleId, TimeSlot slot,
            UUID ignoredLessonId);

    Mono<Map<UUID, List<TimeSlot>>> busy(Collection<UUID> resourceIds, TimeSlot window);

    Mono<Unavailability> insert(Unavailability unavailability);

    Mono<Unavailability> findUnavailability(UUID id);

    Mono<Void> cancelUnavailability(UUID id);

    Mono<Map<UUID, List<WeeklySlot>>> availabilityAt(UUID siteId);

    Mono<Map<UUID, List<WeeklySlot>>> availabilityBySite(UUID instructorId);

    Mono<Void> replaceAvailability(UUID organizationId, UUID siteId, UUID instructorId, List<WeeklySlot> slots);

    Mono<Map<UUID, Set<LicenceCode>>> instructorLicences(UUID organizationId);

    Mono<Void> replaceInstructorLicences(UUID organizationId, UUID instructorId, Set<LicenceCode> licences);
}
