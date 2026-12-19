package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Une version d'offre.
 *
 * <pre>DRAFT ──publish──▶ PUBLISHED ──withdraw──▶ WITHDRAWN
 *                        └──── validUntil dépassé ────▶ EXPIRED</pre>
 *
 * Publiée, elle ne change plus. Pour la modifier il faut qu'elle soit retirée ou expirée, puis créer une
 * nouvelle version ; les inscriptions existantes gardent la leur.
 */
public record Offer(UUID id, UUID versionId, UUID organizationId, UUID siteId, int versionNumber, Status status,
        OfferTerms terms, int seatsTaken, Instant publishedAt, Instant createdAt, int version) {

    public enum Status { DRAFT, PUBLISHED, EXPIRED, WITHDRAWN }

    /** @param current version précédente, ou nul pour une nouvelle offre */
    public static Offer draft(UUID organizationId, UUID siteId, Offer current, OfferTerms terms, Instant now) {
        return new Offer(current == null ? UUID.randomUUID() : current.id(), UUID.randomUUID(), organizationId,
                siteId, current == null ? 1 : current.versionNumber() + 1, Status.DRAFT, terms, 0, null, now, 1);
    }

    /** L'expiration dépend de l'heure : elle se lit ici, aucun traitement ne doit passer la constater. */
    public Status statusAt(Instant now) {
        return status == Status.PUBLISHED && !now.isBefore(terms.validUntil()) ? Status.EXPIRED : status;
    }

    public boolean full() {
        return terms.capacity() != null && seatsTaken >= terms.capacity();
    }

    public Offer edit(OfferTerms newTerms) {
        if (status != Status.DRAFT) {
            throw DomainException.conflict("OFFER_NOT_EDITABLE", "Une offre publiée ne peut plus être modifiée.");
        }
        return with(status, newTerms, publishedAt);
    }

    public Offer publish(Instant now) {
        if (status != Status.DRAFT) {
            throw DomainException.conflict("OFFER_NOT_DRAFT", "Seul un brouillon peut être publié.");
        }
        if (!now.isBefore(terms.validUntil())) {
            throw DomainException.rule("OFFER_VALIDITY_INVALID", "La date de fin de validité est déjà passée.");
        }
        return with(Status.PUBLISHED, terms, now);
    }

    public Offer withdraw(Instant now) {
        if (statusAt(now) != Status.PUBLISHED) {
            throw DomainException.conflict("OFFER_NOT_PUBLISHED", "Seule une offre publiée peut être retirée.");
        }
        return with(Status.WITHDRAWN, terms, publishedAt);
    }

    public Offer expire(Instant now) {
        return statusAt(now) == Status.EXPIRED && status != Status.EXPIRED ? with(Status.EXPIRED, terms, publishedAt)
                : this;
    }

    public void requireReplaceable(Instant now) {
        Status current = statusAt(now);
        if (current != Status.EXPIRED && current != Status.WITHDRAWN) {
            throw DomainException.conflict("OFFER_STILL_PUBLISHED",
                    "Une nouvelle version n'est possible que si l'offre est expirée ou retirée.");
        }
    }

    public void requireAvailable(Instant now) {
        if (statusAt(now) != Status.PUBLISHED || now.isBefore(terms.validFrom())) {
            throw DomainException.conflict("OFFER_NOT_AVAILABLE", "Cette offre n'est pas disponible.");
        }
        if (full()) throw fullError();
    }

    public static DomainException fullError() {
        return DomainException.conflict("OFFER_FULL", "Cette offre a atteint son nombre maximal d'inscrits.");
    }

    private Offer with(Status next, OfferTerms newTerms, Instant published) {
        return new Offer(id, versionId, organizationId, siteId, versionNumber, next, newTerms, seatsTaken, published,
                createdAt, version + 1);
    }
}
