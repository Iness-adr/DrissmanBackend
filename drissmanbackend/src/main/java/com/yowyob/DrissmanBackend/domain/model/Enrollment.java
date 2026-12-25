package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Inscription.
 *
 * <pre>DRAFT ──submit──▶ SUBMITTED ──première échéance payée──▶ ACTIVE ──▶ COMPLETED
 *   └───────────────────┴────────── annulation par le gérant ──┴──▶ TERMINATED</pre>
 *
 * L'activation est automatique, sans validation du gérant. {@code fileStatus} suit les pièces destinées à
 * l'examen national : il est indépendant et ne bloque jamais la formation.
 *
 * @param seatHeld une place de l'offre lui est réservée (paiement en cours ou inscription active)
 */
public record Enrollment(UUID id, UUID organizationId, UUID siteId, UUID offerVersionId, UUID quoteId,
        PersonRef student, LicenceCode licenceCategory, EnrollmentStatus status, FileStatus fileStatus,
        String fileDecisionReason, PersonRef instructor, boolean seatHeld, String termsVersion, Instant createdAt,
        Instant submittedAt, Instant activatedAt) {

    public static Enrollment open(Quote quote, Offer offer, PersonRef student, Instant now) {
        return new Enrollment(UUID.randomUUID(), offer.organizationId(), offer.siteId(), offer.versionId(),
                quote.id(), student, offer.terms().licenceCategory(), EnrollmentStatus.DRAFT, FileStatus.PENDING,
                null, null, false, null, now, null, null);
    }

    /** État d'avancement montré à l'élève (EF-ELV-004). */
    public EnrollmentProgress progress() {
        return EnrollmentProgress.of(status, fileStatus);
    }

    public void requireActive() {
        if (status != EnrollmentStatus.ACTIVE) {
            throw DomainException.rule("ENROLLMENT_NOT_ACTIVE",
                    "Une séance ne peut être planifiée que pour une inscription active.");
        }
    }

    public Enrollment submit(String acceptedTerms, Instant now) {
        require(EnrollmentStatus.DRAFT);
        return with(EnrollmentStatus.SUBMITTED, fileStatus, fileDecisionReason, instructor, seatHeld, acceptedTerms,
                now, null);
    }

    public Enrollment holdSeat() {
        return with(status, fileStatus, fileDecisionReason, instructor, true, termsVersion, submittedAt, activatedAt);
    }

    public Enrollment releaseSeat() {
        return with(status, fileStatus, fileDecisionReason, instructor, false, termsVersion, submittedAt,
                activatedAt);
    }

    public Enrollment activate(Instant now) {
        require(EnrollmentStatus.SUBMITTED);
        return with(EnrollmentStatus.ACTIVE, fileStatus, fileDecisionReason, instructor, true, termsVersion,
                submittedAt, now);
    }

    public Enrollment terminate() {
        if (status == EnrollmentStatus.TERMINATED || status == EnrollmentStatus.COMPLETED) throw invalidTransition();
        return with(EnrollmentStatus.TERMINATED, fileStatus, fileDecisionReason, instructor, false, termsVersion,
                submittedAt, activatedAt);
    }

    public Enrollment withInstructor(PersonRef person) {
        requireOpen();
        return with(status, fileStatus, fileDecisionReason, person, seatHeld, termsVersion, submittedAt, activatedAt);
    }

    public Enrollment withFile(FileStatus next, String reason) {
        return with(status, next, reason, instructor, seatHeld, termsVersion, submittedAt, activatedAt);
    }

    public void requireOpen() {
        if (status == EnrollmentStatus.TERMINATED) throw invalidTransition();
    }

    /**
     * Décision d'équipe (25/12/2026) : le dossier ne se dépose qu'une fois l'inscription terminée (active) et toutes
     * les tranches payées. EF-ELV-003 ne fixe pas ce moment.
     */
    public void requireDocumentsAllowed(List<DueInstallment> installments) {
        requireOpen();
        if (status == EnrollmentStatus.DRAFT || status == EnrollmentStatus.SUBMITTED) {
            throw DomainException.rule("ENROLLMENT_NOT_ACTIVE",
                    "Le dossier se dépose une fois l'inscription confirmée par le paiement.");
        }
        if (installments.stream().anyMatch(i -> i.paidAt() == null)) {
            throw DomainException.rule("INSTALLMENTS_NOT_PAID",
                    "Le dossier se dépose une fois toutes les tranches payées.");
        }
    }

    private void require(EnrollmentStatus expected) {
        if (status != expected) throw invalidTransition();
    }

    public DomainException invalidTransition() {
        return DomainException.conflict("INVALID_STATUS_TRANSITION",
                "Action impossible pour une inscription au statut " + status + ".");
    }

    private Enrollment with(EnrollmentStatus next, FileStatus file, String fileReason, PersonRef person, boolean seat,
            String terms, Instant submitted, Instant activated) {
        return new Enrollment(id, organizationId, siteId, offerVersionId, quoteId, student, licenceCategory, next,
                file, fileReason, person, seat, terms, createdAt, submitted, activated);
    }
}
