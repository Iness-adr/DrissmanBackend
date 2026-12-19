package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.util.UUID;

/** @param orderId ordre de paiement du Kernel ; nul tant que le Kernel n'a pas répondu */
public record Payment(UUID id, UUID organizationId, UUID siteId, UUID enrollmentId, UUID installmentId,
        UUID studentId, long amount, Method method, String payerPhone, Status status, String orderId,
        String providerReference, String redirectUrl, String failureReason, Instant createdAt,
        Instant reconciledAt) {

    public enum Method { ORANGE_MONEY, MTN_MOBILE_MONEY, CARD }

    /** UNALLOCATED : argent reçu mais impossible à affecter (offre complète, échéance déjà payée…) ; au gérant d'agir. */
    public enum Status { PENDING, SUCCEEDED, FAILED, UNALLOCATED }

    public static Payment start(Enrollment e, DueInstallment installment, Method method, String phone, Instant now) {
        return new Payment(UUID.randomUUID(), e.organizationId(), e.siteId(), e.id(), installment.id(),
                e.student().id(), installment.amount(), method, phone, Status.PENDING, null, null, null, null, now,
                null);
    }

    public boolean pending() {
        return status == Status.PENDING;
    }

    /** Un paiement en échec peut encore être confirmé par l'opérateur, tant que son ordre est connu. */
    public boolean mayStillSucceed() {
        return pending() || status == Status.FAILED && orderId != null;
    }

    /** L'ordre d'un paiement ne change plus une fois connu. */
    public Payment withOrder(String order, String reference, String redirect) {
        return new Payment(id, organizationId, siteId, enrollmentId, installmentId, studentId, amount, method,
                payerPhone, status, orderId == null ? order : orderId,
                reference == null ? providerReference : reference, redirect == null ? redirectUrl : redirect,
                failureReason, createdAt, reconciledAt);
    }

    public Payment settle(Status result, String reason, Instant now) {
        return new Payment(id, organizationId, siteId, enrollmentId, installmentId, studentId, amount, method,
                payerPhone, result, orderId, providerReference, redirectUrl, reason, createdAt, now);
    }
}
