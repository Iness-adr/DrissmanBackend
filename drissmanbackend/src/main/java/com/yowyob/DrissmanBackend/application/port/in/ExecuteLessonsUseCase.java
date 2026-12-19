package com.yowyob.DrissmanBackend.application.port.in;

import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.Lesson;
import java.time.Instant;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Exécution par le moniteur affecté (EF-MON-004, EF-MON-005). */
public interface ExecuteLessonsUseCase {
    Mono<Lesson> start(AuthenticatedUser user, UUID idempotencyKey, UUID lessonId, Instant occurredAt);

    Mono<Lesson> complete(AuthenticatedUser user, UUID idempotencyKey, UUID lessonId, Instant occurredAt);

    Mono<Lesson> declareNoShow(AuthenticatedUser user, UUID idempotencyKey, UUID lessonId, Instant occurredAt);
}
