package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.domain.model.AbsenceReport;
import java.util.UUID;
import reactor.core.publisher.Mono;

public interface AbsenceReportRepositoryPort {
    /** Une même personne ne signale qu'une fois la même séance au même horaire. */
    Mono<AbsenceReport> insert(AbsenceReport report);

    Mono<AbsenceReport> find(UUID id);

    Mono<Page<AbsenceReport>> searchBySite(UUID siteId, int page, int size);
}
