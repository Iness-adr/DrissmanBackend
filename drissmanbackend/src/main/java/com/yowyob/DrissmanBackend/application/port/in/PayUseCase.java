package com.yowyob.DrissmanBackend.application.port.in;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.Payment;
import java.time.LocalDate;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Paiement des échéances par le Kernel, et activation automatique (EF-ELV-008 et 009, RM-009). */
public interface PayUseCase {
    Mono<Payment> pay(AuthenticatedUser user, UUID idempotencyKey, UUID enrollmentId, UUID installmentId,
            Payment.Method method, String phone);

    /** Un paiement en cours est d'abord revérifié auprès du Kernel. */
    Mono<Payment> payment(AuthenticatedUser user, UUID paymentId);

    Mono<Page<Payment>> payments(AuthenticatedUser user, UUID enrollmentId, int page, int size);

    /** Encaissements d'un site. Le statut UNALLOCATED liste ceux que le gérant doit traiter. Dates incluses. */
    Mono<Page<Payment>> sitePayments(AuthenticatedUser user, UUID siteId, Payment.Status status, LocalDate from,
            LocalDate to, int page, int size);

    /** Signal reçu du Kernel : on relit l'ordre, on ne croit jamais son contenu. */
    Mono<Void> notified(String orderId);

    /** Vérifie les paiements en cours, au cas où la notification n'arrive jamais. */
    Mono<Void> reconcile();
}
