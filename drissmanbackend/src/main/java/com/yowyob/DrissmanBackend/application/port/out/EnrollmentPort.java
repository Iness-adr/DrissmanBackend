package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.domain.model.DueInstallment;
import com.yowyob.DrissmanBackend.domain.model.Enrollment;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentStatus;
import com.yowyob.DrissmanBackend.domain.model.FileStatus;
import com.yowyob.DrissmanBackend.domain.model.QuotaMovement;
import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Inscriptions, échéances et grand livre des minutes. */
public interface EnrollmentPort {
    Mono<Enrollment> insert(Enrollment enrollment);

    /** Échoue avec ENROLLMENT_ALREADY_ACTIVE si l'élève a déjà une inscription active dans cette catégorie. */
    Mono<Enrollment> update(Enrollment enrollment);

    Mono<Enrollment> find(UUID id);

    Mono<Enrollment> findForUpdate(UUID id);

    Mono<Page<Enrollment>> search(UUID studentId, UUID siteId, EnrollmentStatus status, FileStatus fileStatus,
            int page, int size);

    Mono<Void> insertInstallments(Enrollment enrollment, List<DueInstallment> installments);

    Mono<List<DueInstallment>> installments(UUID enrollmentId);

    Mono<List<QuotaMovement>> movements(UUID enrollmentId);

    Mono<Void> record(Enrollment enrollment, QuotaMovement movement);
}
