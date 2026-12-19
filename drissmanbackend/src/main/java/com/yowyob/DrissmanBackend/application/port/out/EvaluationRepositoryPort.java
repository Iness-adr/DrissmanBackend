package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.domain.model.Evaluation;
import java.util.UUID;
import reactor.core.publisher.Mono;

public interface EvaluationRepositoryPort {
    /** Échoue avec EVALUATION_ALREADY_EXISTS si cette version existe déjà pour la séance. */
    Mono<Evaluation> insert(Evaluation evaluation);

    /** Dernière version. */
    Mono<Evaluation> find(UUID id);

    /** Dernière version de chaque évaluation, la plus récente d'abord. */
    Mono<Page<Evaluation>> byEnrollment(UUID enrollmentId, int page, int size);
}
