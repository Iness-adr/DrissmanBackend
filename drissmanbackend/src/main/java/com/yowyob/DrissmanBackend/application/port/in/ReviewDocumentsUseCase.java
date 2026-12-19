package com.yowyob.DrissmanBackend.application.port.in;

import com.yowyob.DrissmanBackend.application.port.out.FileStoragePort.StoredFile;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.DocumentType;
import com.yowyob.DrissmanBackend.domain.model.Enrollment;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentDocument;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Pièces du dossier d'examen national (EF-ELV-003 et 004, EF-SEC-001 à 004). */
public interface ReviewDocumentsUseCase {
    Mono<EnrollmentDocument> upload(AuthenticatedUser user, UUID enrollmentId, DocumentType type, StoredFile file);

    Mono<EnrollmentFile> documents(AuthenticatedUser user, UUID enrollmentId);

    Mono<StoredFile> content(AuthenticatedUser user, UUID documentId);

    Mono<EnrollmentDocument> decide(AuthenticatedUser user, UUID documentId, boolean valid, String reason,
            LocalDate expiresAt);

    Mono<Enrollment> decideFile(AuthenticatedUser user, UUID enrollmentId, boolean complete, String reason);

    record EnrollmentFile(List<EnrollmentDocument> documents, List<DocumentType> missing,
            List<DocumentType> expired) {
    }
}
