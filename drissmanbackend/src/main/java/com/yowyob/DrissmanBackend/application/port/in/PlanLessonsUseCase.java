package com.yowyob.DrissmanBackend.application.port.in;

import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.AvailableSlot;
import com.yowyob.DrissmanBackend.domain.model.Lesson;
import com.yowyob.DrissmanBackend.domain.model.TimeSlot;
import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Planification par le gérant (EF-GER-008 à 010). */
public interface PlanLessonsUseCase {
    Mono<Lesson> plan(AuthenticatedUser user, UUID idempotencyKey, PlanCommand command);

    Mono<Lesson> reschedule(AuthenticatedUser user, UUID idempotencyKey, RescheduleCommand command);

    Mono<Lesson> cancel(AuthenticatedUser user, UUID lessonId, int expectedVersion, String reason);

    Mono<List<AvailableSlot>> searchSlots(AuthenticatedUser user, SlotQuery query);

    record PlanCommand(UUID siteId, UUID enrollmentId, UUID instructorId, UUID vehicleId, TimeSlot slot,
            String meetingPoint) {
    }

    record RescheduleCommand(UUID lessonId, int expectedVersion, UUID instructorId, UUID vehicleId, TimeSlot slot,
            String reason) {
    }

    /** {@code instructorId} et {@code vehicleId} sont facultatifs. */
    record SlotQuery(UUID siteId, UUID enrollmentId, TimeSlot window, int minutes, UUID instructorId,
            UUID vehicleId) {
    }
}
