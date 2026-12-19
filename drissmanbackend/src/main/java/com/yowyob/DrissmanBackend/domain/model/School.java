package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Auto-école. Son créateur en est le propriétaire : il a d'emblée tous les droits sur tous ses sites et peut
 * gérer lui-même ou nommer des gérants. Elle n'apparaît dans la vitrine qu'une fois approuvée (EF-SADM-002).
 *
 * @param id identifiant de l'organisation dans le Kernel
 */
public record School(UUID id, UUID ownerId, String legalName, String tradeName, String approvalNumber,
        Address address, String phone, String email, SchoolStatus status, Instant createdAt) {

    public enum Decision {
        APPROVE(SchoolStatus.ACTIVE, SchoolStatus.PENDING, SchoolStatus.REJECTED),
        REJECT(SchoolStatus.REJECTED, SchoolStatus.PENDING),
        SUSPEND(SchoolStatus.SUSPENDED, SchoolStatus.ACTIVE),
        REACTIVATE(SchoolStatus.ACTIVE, SchoolStatus.SUSPENDED),
        DEACTIVATE(SchoolStatus.DEACTIVATED, SchoolStatus.ACTIVE, SchoolStatus.SUSPENDED);

        private final SchoolStatus result;
        private final Set<SchoolStatus> from;

        Decision(SchoolStatus result, SchoolStatus... from) {
            this.result = result;
            this.from = Set.of(from);
        }
    }

    public School decide(Decision decision) {
        if (!decision.from.contains(status)) {
            throw DomainException.conflict("INVALID_STATUS_TRANSITION",
                    "Décision impossible pour une auto-école au statut " + status + ".");
        }
        return new School(id, ownerId, legalName, tradeName, approvalNumber, address, phone, email, decision.result,
                createdAt);
    }
}
