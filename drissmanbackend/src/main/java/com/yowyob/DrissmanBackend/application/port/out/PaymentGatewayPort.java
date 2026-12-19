package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.domain.model.Payment;
import java.math.BigDecimal;
import reactor.core.publisher.Mono;

/** Ordres de paiement du Kernel. DRISSMAN ne parle jamais à un opérateur directement. */
public interface PaymentGatewayPort {

    /** Crée l'ordre. La clé d'idempotence est l'identifiant du paiement : rejouer ne crée pas un second ordre. */
    Mono<Order> create(Payment payment, String description);

    /** Relit l'état de l'ordre auprès de l'opérateur. */
    Mono<Order> refresh(String orderId);

    /** @param outcome PENDING tant que le Kernel n'annonce pas clairement un succès ou un échec */
    record Order(String id, Payment.Status outcome, BigDecimal amount, String currency, String providerReference,
            String redirectUrl) {
    }
}
