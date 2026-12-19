package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.domain.model.EnrollmentDocument;
import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

public interface EnrollmentDocumentRepositoryPort {
    Mono<EnrollmentDocument> insert(EnrollmentDocument document);

    Mono<EnrollmentDocument> update(EnrollmentDocument document);

    Mono<EnrollmentDocument> find(UUID id);

    /** Toutes les versions, la plus récente d'abord. */
    Mono<List<EnrollmentDocument>> byEnrollment(UUID enrollmentId);
}
