package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.adapter.in.web.CatalogueViews.InstallmentView;
import com.yowyob.DrissmanBackend.adapter.in.web.CatalogueViews.Money;
import com.yowyob.DrissmanBackend.application.port.in.EnrollUseCase.Account;
import com.yowyob.DrissmanBackend.application.port.in.EnrollUseCase.Contract;
import com.yowyob.DrissmanBackend.application.port.in.EnrollUseCase.QuotedOffer;
import com.yowyob.DrissmanBackend.domain.model.DocumentType;
import com.yowyob.DrissmanBackend.domain.model.DueInstallment;
import com.yowyob.DrissmanBackend.domain.model.Enrollment;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentDocument;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentProgress;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentStatus;
import com.yowyob.DrissmanBackend.domain.model.Evaluation;
import com.yowyob.DrissmanBackend.domain.model.FileStatus;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.OfferTerms;
import com.yowyob.DrissmanBackend.domain.model.Payment;
import com.yowyob.DrissmanBackend.domain.model.PersonRef;
import com.yowyob.DrissmanBackend.domain.model.Settlement;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Formes JSON du parcours de l'élève. */
final class EnrollmentViews {

    private EnrollmentViews() {
    }

    record QuoteLine(String label, Money amount) {
    }

    record QuoteView(UUID id, UUID offerId, UUID offerVersionId, List<QuoteLine> lines, Money total,
            int theoryMinutes, int practicalMinutes, List<InstallmentView> installments, Instant createdAt,
            Instant validUntil) {
        static QuoteView of(QuotedOffer q) {
            OfferTerms t = q.offer().terms();
            List<QuoteLine> lines = new ArrayList<>(List.of(new QuoteLine("Formation", Money.of(t.trainingPrice()))));
            if (t.examFeeIncluded()) lines.add(new QuoteLine("Frais d'examen", Money.of(t.examFee())));
            return new QuoteView(q.quote().id(), q.offer().id(), q.offer().versionId(), lines,
                    Money.of(t.totalPrice()), t.theoryMinutes(), t.practicalMinutes(), InstallmentView.of(t),
                    q.quote().createdAt(), t.validUntil());
        }
    }

    record EnrollmentView(UUID id, PersonRef student, UUID organizationId, UUID siteId, UUID offerVersionId,
            UUID quoteId, LicenceCode licenceCategory, EnrollmentStatus status, FileStatus fileStatus,
            EnrollmentProgress progress, String fileDecisionReason, PersonRef instructor, Instant createdAt,
            Instant submittedAt, Instant activatedAt) {
        static EnrollmentView of(Enrollment e) {
            return new EnrollmentView(e.id(), e.student(), e.organizationId(), e.siteId(), e.offerVersionId(),
                    e.quoteId(), e.licenceCategory(), e.status(), e.fileStatus(), e.progress(),
                    e.fileDecisionReason(), e.instructor(), e.createdAt(), e.submittedAt(), e.activatedAt());
        }
    }

    record ContractView(UUID id, UUID enrollmentId, UUID offerVersionId, String offerName, Money totalPrice,
            Money examFee, boolean examFeeIncluded, int theoryMinutes, int practicalMinutes, String cancellationPolicy,
            String termsVersion, Instant acceptedAt, List<Object> amendments) {
        static ContractView of(Contract c) {
            OfferTerms t = c.offer().terms();
            return new ContractView(c.enrollment().id(), c.enrollment().id(), c.offer().versionId(), t.name(),
                    Money.of(t.totalPrice()), Money.of(t.examFee()), t.examFeeIncluded(), t.theoryMinutes(),
                    t.practicalMinutes(), t.cancellationPolicy(), c.enrollment().termsVersion(),
                    c.enrollment().submittedAt(), List.of());
        }
    }

    record DueView(UUID id, int rank, Money amount, LocalDate dueDate, DueInstallment.Status status, Instant paidAt) {
    }

    record AccountView(UUID enrollmentId, Money netDue, Money paid, Money adjustments, Money balance,
            Settlement.Status settlementStatus, List<DueView> installments, List<Object> charges) {
        static AccountView of(Account a) {
            Settlement s = a.settlement();
            return new AccountView(a.enrollmentId(), Money.of(s.netDue()), Money.of(s.paid()), Money.of(0),
                    Money.of(s.balance()), s.status().orElse(null), a.installments().stream()
                            .map(i -> new DueView(i.id(), i.rank(), Money.of(i.amount()), i.dueDate(),
                                    i.statusOn(a.today()), i.paidAt())).toList(), List.of());
        }
    }

    record PaymentView(UUID id, UUID enrollmentId, UUID installmentId, Money amount, Payment.Method method,
            Payment.Status status, String providerReference, String redirectUrl, String failureReason,
            Instant createdAt, Instant reconciledAt) {
        static PaymentView of(Payment p) {
            return new PaymentView(p.id(), p.enrollmentId(), p.installmentId(), Money.of(p.amount()), p.method(),
                    p.status(), p.providerReference(), p.redirectUrl(), p.failureReason(), p.createdAt(),
                    p.reconciledAt());
        }
    }

    record DocumentView(UUID id, DocumentType documentType, int versionNumber, String fileName,
            EnrollmentDocument.Status status, String rejectionReason, Instant uploadedAt, LocalDate expiresAt) {
        static DocumentView of(EnrollmentDocument d, LocalDate today) {
            return new DocumentView(d.id(), d.documentType(), d.versionNumber(), d.fileName(), d.statusOn(today),
                    d.rejectionReason(), d.uploadedAt(), d.expiresAt());
        }
    }

    record DocumentsView(List<DocumentView> documents, List<DocumentType> missing, List<DocumentType> expired) {
    }

    record EvaluationView(UUID id, UUID lessonId, int versionNumber, BigDecimal vehicleKnowledge, BigDecimal traffic,
            BigDecimal parking, BigDecimal total, boolean thresholdsMet, String observations, Instant evaluatedAt) {
        static EvaluationView of(Evaluation e) {
            return new EvaluationView(e.id(), e.lessonId(), e.versionNumber(), e.marks().vehicleKnowledge(),
                    e.marks().traffic(), e.marks().parking(), e.marks().total(), e.marks().thresholdsMet(),
                    e.observations(), e.evaluatedAt());
        }
    }
}
