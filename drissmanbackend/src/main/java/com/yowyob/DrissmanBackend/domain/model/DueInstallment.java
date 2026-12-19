package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Échéance d'une inscription, calculée à la soumission. */
public record DueInstallment(UUID id, int rank, long amount, LocalDate dueDate, Instant paidAt) {

    public enum Status { DUE, PAID, OVERDUE }

    public Status statusOn(LocalDate today) {
        return paidAt != null ? Status.PAID : dueDate.isBefore(today) ? Status.OVERDUE : Status.DUE;
    }
}
