package com.yowyob.DrissmanBackend.application.port.in;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.DueInstallment;
import com.yowyob.DrissmanBackend.domain.model.Enrollment;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentStatus;
import com.yowyob.DrissmanBackend.domain.model.FileStatus;
import com.yowyob.DrissmanBackend.domain.model.Offer;
import com.yowyob.DrissmanBackend.domain.model.Quote;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Devis, inscription, contrat et échéancier (EF-VIS-008, EF-ELV-002 à 007, EF-GER-002, 005 et 006). */
public interface EnrollUseCase {
    Mono<QuotedOffer> quote(AuthenticatedUser user, UUID idempotencyKey, UUID offerId);

    Mono<QuotedOffer> quote(AuthenticatedUser user, UUID quoteId);

    Mono<Enrollment> open(AuthenticatedUser user, UUID idempotencyKey, UUID quoteId);

    Mono<Enrollment> submit(AuthenticatedUser user, UUID idempotencyKey, UUID enrollmentId, String termsVersion);

    Mono<Enrollment> enrollment(AuthenticatedUser user, UUID enrollmentId);

    Mono<Page<Enrollment>> mine(AuthenticatedUser user, int page, int size);

    Mono<Page<Enrollment>> bySite(AuthenticatedUser user, UUID siteId, EnrollmentStatus status, FileStatus fileStatus,
            int page, int size);

    Mono<Enrollment> assignInstructor(AuthenticatedUser user, UUID enrollmentId, UUID instructorId);

    /** Annule l'inscription et ses séances encore planifiées. Aucun remboursement. */
    Mono<Enrollment> terminate(AuthenticatedUser user, UUID enrollmentId, String reason);

    Mono<Contract> contract(AuthenticatedUser user, UUID enrollmentId);

    Mono<Account> account(AuthenticatedUser user, UUID enrollmentId);

    record QuotedOffer(Quote quote, Offer offer) {
    }

    record Contract(Enrollment enrollment, Offer offer) {
    }

    record Account(UUID enrollmentId, List<DueInstallment> installments, LocalDate today) {
        public long netDue() {
            return installments.stream().mapToLong(DueInstallment::amount).sum();
        }

        public long paid() {
            return installments.stream().filter(i -> i.paidAt() != null).mapToLong(DueInstallment::amount).sum();
        }
    }
}
