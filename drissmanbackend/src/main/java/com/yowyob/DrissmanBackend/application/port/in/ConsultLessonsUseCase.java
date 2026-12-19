package com.yowyob.DrissmanBackend.application.port.in;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.Lesson;
import com.yowyob.DrissmanBackend.domain.model.LessonCounts;
import com.yowyob.DrissmanBackend.domain.model.LessonStatus;
import com.yowyob.DrissmanBackend.domain.model.QuotaBalance;
import com.yowyob.DrissmanBackend.domain.model.QuotaMovement;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Consultation du planning et des minutes (EF-ELV-005, EF-ELV-014, EF-MON-002). */
public interface ConsultLessonsUseCase {
    Mono<Lesson> get(AuthenticatedUser user, UUID lessonId);

    Mono<Page<Lesson>> mine(AuthenticatedUser user, Filter filter);

    Mono<Page<Lesson>> bySite(AuthenticatedUser user, UUID siteId, Filter filter);

    Mono<Quotas> quotas(AuthenticatedUser user, UUID enrollmentId);

    record Filter(UUID instructorId, UUID vehicleId, LessonStatus status, Instant from, Instant to, int page,
            int size, boolean descending) {
    }

    record Quotas(QuotaBalance theory, QuotaBalance practice, LessonCounts lessons, List<QuotaMovement> movements) {
    }
}
