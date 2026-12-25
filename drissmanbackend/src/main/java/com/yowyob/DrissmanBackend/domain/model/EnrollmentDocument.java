package com.yowyob.DrissmanBackend.domain.model;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Une version d'une pièce. Remplacer une pièce crée une version et garde l'ancienne (EF-ELV-003).
 *
 * @param sha256 empreinte du contenu (DOM-06) ; nulle pour les pièces déposées avant son introduction
 */
public record EnrollmentDocument(UUID id, UUID organizationId, UUID siteId, UUID enrollmentId, UUID studentId,
        DocumentType documentType, int versionNumber, UUID fileId, String fileName, String sha256, Status status,
        String rejectionReason, LocalDate expiresAt, Instant uploadedAt) {

    public enum Status { PENDING, VALID, REFUSED, EXPIRED }

    /** Empreinte SHA-256 en hexadécimal minuscule (DOM-06). */
    public static String fingerprint(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 est fourni par toute JVM", e);
        }
    }

    /** Dernière version déposée pour ce type de pièce, s'il y en a une. */
    public static Optional<EnrollmentDocument> latest(List<EnrollmentDocument> all, DocumentType type) {
        return all.stream().filter(d -> d.documentType() == type)
                .max((a, b) -> Integer.compare(a.versionNumber(), b.versionNumber()));
    }

    /**
     * Redépôt du même fichier (DOM-06, idempotence) : il ne crée pas de nouvelle version.
     *
     * @return la version existante si ce contenu est déjà la dernière version, en attente ou valide ; vide si le
     *         contenu est nouveau
     * @throws DomainException si ce contenu est la dernière version et qu'il a été refusé ou a expiré : le
     *         redéposer ne changerait rien
     */
    public static Optional<EnrollmentDocument> sameAsLatest(List<EnrollmentDocument> all, DocumentType type,
            String sha256, LocalDate today) {
        return latest(all, type).filter(d -> sha256.equals(d.sha256())).map(d -> {
            Status current = d.statusOn(today);
            if (current == Status.REFUSED || current == Status.EXPIRED) {
                throw DomainException.conflict("SAME_FILE_ALREADY_REJECTED",
                        "Ce fichier a déjà été refusé ou est expiré : déposez-en un autre.");
            }
            return d;
        });
    }

    public Status statusOn(LocalDate today) {
        return status == Status.VALID && expiresAt != null && expiresAt.isBefore(today) ? Status.EXPIRED : status;
    }

    public EnrollmentDocument decide(boolean valid, String reason, LocalDate expiry) {
        if (status != Status.PENDING) {
            throw DomainException.conflict("DOCUMENT_ALREADY_DECIDED", "Cette pièce a déjà été examinée.");
        }
        return new EnrollmentDocument(id, organizationId, siteId, enrollmentId, studentId, documentType,
                versionNumber, fileId, fileName, sha256, valid ? Status.VALID : Status.REFUSED, valid ? null : reason,
                valid ? expiry : null, uploadedAt);
    }
}
