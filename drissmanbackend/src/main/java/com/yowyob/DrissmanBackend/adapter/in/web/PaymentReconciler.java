package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.application.port.in.PayUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Active une inscription payée même si la notification du Kernel s'est perdue. */
@Component
public class PaymentReconciler {

    private static final Logger LOGGER = LoggerFactory.getLogger(PaymentReconciler.class);

    private final PayUseCase payments;

    public PaymentReconciler(PayUseCase payments) {
        this.payments = payments;
    }

    @Scheduled(fixedDelayString = "${drissman.payment.check-delay}", initialDelayString = "${drissman.payment.check-delay}")
    public void run() {
        try {
            payments.reconcile().block();
        } catch (RuntimeException e) {
            LOGGER.warn("Vérification des paiements reportée au prochain passage", e);
        }
    }
}
