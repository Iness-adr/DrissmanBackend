package com.yowyob.DrissmanBackend.domain.model;

import java.util.List;
import java.util.Optional;

/**
 * Règlement d'une inscription : ce qui est dû, ce qui est payé et ce qui reste (EF-ELV-007), en XAF.
 *
 * <p>Il est calculé à partir de l'échéancier, jamais stocké. Seules les échéances payées comptent : un paiement en
 * attente, refusé ou non affecté ne remplit pas {@link DueInstallment#paidAt()}.
 */
public record Settlement(long netDue, long paid) {

    /** Le retard n'y figure pas : il reste l'état d'une échéance ({@link DueInstallment.Status#OVERDUE}). */
    public enum Status { INITIATED, PARTIALLY_SETTLED, SETTLED }

    public Settlement {
        if (netDue < 0 || paid < 0 || paid > netDue) {
            throw new IllegalArgumentException("Règlement incohérent : " + paid + " XAF payés sur " + netDue + ".");
        }
    }

    /** @param installments toutes les échéances d'une seule inscription, dans n'importe quel ordre */
    public static Settlement of(List<DueInstallment> installments) {
        return new Settlement(installments.stream().mapToLong(DueInstallment::amount).sum(),
                installments.stream().filter(i -> i.paidAt() != null).mapToLong(DueInstallment::amount).sum());
    }

    public long balance() {
        return netDue - paid;
    }

    /** Vide tant qu'il n'y a rien à régler : un brouillon n'a pas encore d'échéance. */
    public Optional<Status> status() {
        if (netDue == 0) return Optional.empty();
        if (paid == 0) return Optional.of(Status.INITIATED);
        return Optional.of(balance() == 0 ? Status.SETTLED : Status.PARTIALLY_SETTLED);
    }

    public boolean isSettled() {
        return status().filter(Status.SETTLED::equals).isPresent();
    }
}
