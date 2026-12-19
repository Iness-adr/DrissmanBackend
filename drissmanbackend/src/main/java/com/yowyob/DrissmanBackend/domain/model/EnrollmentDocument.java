package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Une version d'une pièce. Remplacer une pièce crée une version et garde l'ancienne (EF-ELV-003). */
public record EnrollmentDocument(UUID id, UUID organizationId, UUID siteId, UUID enrollmentId, UUID studentId,
        DocumentType documentType, int versionNumber, UUID fileId, String fileName, Status status,
        String rejectionReason, LocalDate expiresAt, Instant uploadedAt) {

    public enum Status { PENDING, VALID, REFUSED, EXPIRED }

    public Status statusOn(LocalDate today) {
        return status == Status.VALID && expiresAt != null && expiresAt.isBefore(today) ? Status.EXPIRED : status;
    }

    public EnrollmentDocument decide(boolean valid, String reason, LocalDate expiry) {
        if (status != Status.PENDING) {
            throw DomainException.conflict("DOCUMENT_ALREADY_DECIDED", "Cette pièce a déjà été examinée.");
        }
        return new EnrollmentDocument(id, organizationId, siteId, enrollmentId, studentId, documentType,
                versionNumber, fileId, fileName, valid ? Status.VALID : Status.REFUSED, valid ? null : reason,
                valid ? expiry : null, uploadedAt);
    }
}
