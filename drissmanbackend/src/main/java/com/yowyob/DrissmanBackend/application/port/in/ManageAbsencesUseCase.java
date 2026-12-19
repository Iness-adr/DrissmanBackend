package com.yowyob.DrissmanBackend.application.port.in;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.AbsenceReport;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Prévenir d'une absence, et la lire côté gérant (EF-ELV-015, EF-GER-010). */
public interface ManageAbsencesUseCase {
    Mono<AbsenceReport> report(AuthenticatedUser user, UUID idempotencyKey, UUID lessonId, String reason);

    Mono<Page<AbsenceReport>> bySite(AuthenticatedUser user, UUID siteId, int page, int size);
}
