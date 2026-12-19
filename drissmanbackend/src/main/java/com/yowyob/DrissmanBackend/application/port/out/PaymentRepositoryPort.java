package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.domain.model.Payment;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

public interface PaymentRepositoryPort {
    /** Échoue avec PAYMENT_IN_PROGRESS si un paiement de cette inscription est déjà en cours. */
    Mono<Payment> insert(Payment payment);

    /** Enregistre l'issue. Un paiement réussi solde aussi son échéance. */
    Mono<Payment> update(Payment payment);

    Mono<Payment> find(UUID id);

    Mono<Payment> findForUpdate(UUID id);

    Mono<Page<Payment>> byEnrollment(UUID enrollmentId, int page, int size);

    /** @param status nul pour tous ; {@code from} inclus et {@code to} exclu, nuls sans limite */
    Mono<Page<Payment>> bySite(UUID siteId, Payment.Status status, Instant from, Instant to, int page, int size);

    Mono<Boolean> hasPending(UUID enrollmentId);

    /** Paiement correspondant à un ordre Kernel, quel que soit son état. */
    Mono<Tracked> trackedByOrder(String orderId);

    /** Continue de vérifier un paiement abandonné jusqu'à cette date. */
    Mono<Void> watchLate(UUID paymentId, Instant until);

    /**
     * Paiements les moins récemment vérifiés ; ils sont marqués comme vérifiés maintenant.
     *
     * @param lateNotCheckedSince même seuil que {@code notCheckedSince}, pour les paiements abandonnés
     */
    Mono<List<Tracked>> nextToCheck(Instant notCheckedSince, Instant lateNotCheckedSince, Instant now, int limit);

    record Tracked(UUID paymentId, UUID organizationId) {
    }
}
