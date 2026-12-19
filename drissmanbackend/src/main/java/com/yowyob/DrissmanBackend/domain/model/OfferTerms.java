package com.yowyob.DrissmanBackend.domain.model;

import java.time.Instant;
import java.util.List;

/**
 * Conditions d'une version d'offre. Montants en XAF entiers.
 *
 * @param capacity nombre maximal d'inscrits ; nul si illimité
 */
public record OfferTerms(String name, LicenceCode licenceCategory, long trainingPrice, long examFee,
        boolean examFeeIncluded, int theoryMinutes, int practicalMinutes, List<String> includedServices,
        List<String> excludedServices, String cancellationPolicy, List<DocumentType> additionalDocuments,
        List<Installment> installments, Instant validFrom, Instant validUntil, Integer capacity) {

    public record Installment(int rank, long amount, int dueDaysAfterSubmission) {
    }

    public OfferTerms {
        if (!validUntil.isAfter(validFrom)) {
            throw DomainException.rule("OFFER_VALIDITY_INVALID", "La fin de validité doit suivre son début.");
        }
        if (theoryMinutes + practicalMinutes <= 0) {
            throw DomainException.rule("OFFER_WITHOUT_TRAINING", "L'offre doit contenir des minutes de formation.");
        }
        int previousDue = 0;
        long sum = 0;
        for (int i = 0; i < installments.size(); i++) {
            Installment step = installments.get(i);
            if (step.rank() != i + 1 || step.dueDaysAfterSubmission() < previousDue || step.amount() <= 0) {
                throw DomainException.rule("INSTALLMENTS_INVALID",
                        "Les tranches doivent être numérotées à partir de 1, dans l'ordre des dates, avec un montant.");
            }
            previousDue = step.dueDaysAfterSubmission();
            sum += step.amount();
        }
        // RM-GER-001.
        long total = total(trainingPrice, examFee, examFeeIncluded);
        if (sum != total) {
            throw DomainException.rule("INSTALLMENTS_TOTAL_MISMATCH",
                    "La somme des tranches (" + sum + ") doit être égale au total (" + total + ").");
        }
    }

    /** Montant dû par l'élève : la formation, plus les frais d'examen s'ils sont inclus dans l'offre. */
    public long totalPrice() {
        return total(trainingPrice, examFee, examFeeIncluded);
    }

    private static long total(long trainingPrice, long examFee, boolean included) {
        return trainingPrice + (included ? examFee : 0);
    }
}
