package com.yowyob.DrissmanBackend.application.port.in;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.Evaluation;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Évaluations pratiques (EF-MON-007 et 008, EF-ELV-016). */
public interface EvaluateLessonsUseCase {
    Mono<Evaluation> evaluate(AuthenticatedUser user, UUID idempotencyKey, UUID lessonId, Evaluation.Marks marks,
            String observations);

    Mono<Evaluation> correct(AuthenticatedUser user, UUID evaluationId, Evaluation.Marks marks, String observations,
            String reason);

    Mono<Page<Evaluation>> evaluations(AuthenticatedUser user, UUID enrollmentId, int page, int size);
}
