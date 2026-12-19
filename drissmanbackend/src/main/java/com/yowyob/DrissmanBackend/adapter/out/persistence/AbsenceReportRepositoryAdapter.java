package com.yowyob.DrissmanBackend.adapter.out.persistence;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.out.AbsenceReportRepositoryPort;
import com.yowyob.DrissmanBackend.domain.model.AbsenceReport;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import io.r2dbc.spi.Readable;
import java.time.Instant;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

@Repository
public class AbsenceReportRepositoryAdapter implements AbsenceReportRepositoryPort {

    private final DatabaseClient db;

    public AbsenceReportRepositoryAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<AbsenceReport> insert(AbsenceReport r) {
        return db.sql("""
                INSERT INTO absence_reports (id, organization_id, site_id, lesson_id, lesson_starts_at, student_id,
                    reported_by, reason, reported_at)
                VALUES (:id, :org, :site, :lesson, :startsAt, :student, :by, :reason, :at)""")
                .bind("id", r.id()).bind("org", r.organizationId()).bind("site", r.siteId())
                .bind("lesson", r.lessonId()).bind("startsAt", r.lessonStartsAt()).bind("student", r.studentId())
                .bind("by", r.reportedBy()).bind("reason", r.reason()).bind("at", r.reportedAt())
                .fetch().rowsUpdated()
                .onErrorMap(DataIntegrityViolationException.class, e -> Sql.violatedConstraint(e)
                        .filter("uq_absences_reporter"::equals).<Throwable>map(c -> DomainException.conflict(
                                "ABSENCE_ALREADY_REPORTED", "Vous avez déjà signalé cette absence.")).orElse(e))
                .thenReturn(r);
    }

    @Override
    public Mono<AbsenceReport> find(UUID id) {
        return db.sql("SELECT * FROM absence_reports WHERE id = :id").bind("id", id)
                .map(AbsenceReportRepositoryAdapter::map).one();
    }

    @Override
    public Mono<Page<AbsenceReport>> searchBySite(UUID siteId, int page, int size) {
        return db.sql("SELECT count(*) FROM absence_reports WHERE site_id = :site").bind("site", siteId)
                .mapValue(Long.class).one()
                .flatMap(total -> db.sql("SELECT * FROM absence_reports WHERE site_id = :site"
                                + " ORDER BY reported_at DESC, id LIMIT :size OFFSET :skip").bind("site", siteId)
                        .bind("size", size).bind("skip", (long) page * size)
                        .map(AbsenceReportRepositoryAdapter::map).all().collectList()
                        .map(items -> new Page<>(items, page, size, total)));
    }

    private static AbsenceReport map(Readable row) {
        return new AbsenceReport(row.get("id", UUID.class), row.get("organization_id", UUID.class),
                row.get("site_id", UUID.class), row.get("lesson_id", UUID.class),
                row.get("lesson_starts_at", Instant.class), row.get("student_id", UUID.class),
                row.get("reported_by", UUID.class), row.get("reason", String.class),
                row.get("reported_at", Instant.class));
    }
}
