package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.domain.model.Lesson;
import com.yowyob.DrissmanBackend.domain.model.LessonCounts;
import com.yowyob.DrissmanBackend.domain.model.LessonStatus;
import com.yowyob.DrissmanBackend.domain.model.ResourceKind;
import com.yowyob.DrissmanBackend.domain.model.TimeSlot;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import reactor.core.publisher.Mono;

public interface LessonRepositoryPort {
    /** @throws com.yowyob.DrissmanBackend.domain.model.DomainException SCHEDULE_CONFLICT (via Mono.error) */
    Mono<Lesson> insert(Lesson lesson);

    /** Échoue si la séance a changé depuis sa lecture. */
    Mono<Lesson> update(Lesson lesson);

    Mono<Lesson> find(UUID id);

    /** Lecture avec verrou jusqu'à la fin de la transaction. */
    Mono<Lesson> findForUpdate(UUID id);

    Mono<Page<Lesson>> search(Criteria criteria, int page, int size, boolean descending);

    /** Séances encore planifiées d'une ressource qui chevauchent l'intervalle. */
    Mono<List<Lesson>> plannedDuring(ResourceKind kind, UUID resourceId, TimeSlot slot);

    Mono<Map<LessonStatus, Integer>> minutesByStatus(UUID enrollmentId);

    Mono<LessonCounts> counts(UUID enrollmentId);

    Mono<Boolean> teaches(UUID instructorId, UUID enrollmentId);

    /** Annule toutes les séances encore planifiées d'une inscription ; rend leur nombre. */
    Mono<Long> cancelPlanned(UUID enrollmentId);

    /** Critères nuls ignorés. {@code participantId} : élève ou moniteur de la séance. */
    record Criteria(UUID siteId, UUID participantId, UUID instructorId, UUID vehicleId, LessonStatus status,
            Instant from, Instant to) {
    }
}
