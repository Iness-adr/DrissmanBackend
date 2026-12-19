package com.yowyob.DrissmanBackend.application.service;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.ManageAbsencesUseCase;
import com.yowyob.DrissmanBackend.application.port.out.AbsenceReportRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.AuditPort;
import com.yowyob.DrissmanBackend.application.port.out.LessonRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.application.security.Permission;
import com.yowyob.DrissmanBackend.application.security.SiteAccess;
import com.yowyob.DrissmanBackend.domain.model.AbsenceReport;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
public class AbsenceService implements ManageAbsencesUseCase {

    private final SiteAccess access;
    private final TransactionPort transaction;
    private final IdempotencyGuard idempotency;
    private final AbsenceReportRepositoryPort reports;
    private final LessonRepositoryPort lessons;
    private final AuditPort audit;
    private final Clock clock;

    public AbsenceService(SiteAccess access, TransactionPort transaction, IdempotencyGuard idempotency,
            AbsenceReportRepositoryPort reports, LessonRepositoryPort lessons, AuditPort audit, Clock clock) {
        this.access = access;
        this.transaction = transaction;
        this.idempotency = idempotency;
        this.reports = reports;
        this.lessons = lessons;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public Mono<AbsenceReport> report(AuthenticatedUser user, UUID key, UUID lessonId, String reason) {
        return transaction.execute(user, () -> idempotency.once(user.userId(), key,
                List.of("absence", lessonId, reason), id -> reports.find(id), AbsenceReport::id,
                () -> lessons.findForUpdate(lessonId)
                        .filter(l -> user.userId().equals(l.student().id())
                                || user.userId().equals(l.instructor().id()))
                        .switchIfEmpty(Mono.error(() -> DomainException.notFound("Séance")))
                        .flatMap(l -> reports.insert(AbsenceReport.of(l, user.userId(), reason, clock.instant())))
                        .flatMap(r -> audit.record(new AuditPort.Entry(user,
                                r.reportedBy().equals(r.studentId()) ? "ELEVE" : "MONITEUR", r.organizationId(),
                                "ABSENCE_REPORTED", "ABSENCE_REPORT", r.id(), reason, null, r)).thenReturn(r))));
    }

    @Override
    public Mono<Page<AbsenceReport>> bySite(AuthenticatedUser user, UUID siteId, int page, int size) {
        return access.require(user, siteId, Permission.LESSON_PLAN)
                .then(Mono.defer(() -> transaction.execute(user, () -> reports.searchBySite(siteId, page, size))));
    }
}
