package com.yowyob.DrissmanBackend.adapter.out.persistence;

import static com.yowyob.DrissmanBackend.adapter.out.persistence.Sql.bindNullable;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.out.EvaluationRepositoryPort;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.Evaluation;
import io.r2dbc.spi.Readable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

@Repository
public class EvaluationRepositoryAdapter implements EvaluationRepositoryPort {

    private final DatabaseClient db;

    public EvaluationRepositoryAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Evaluation> insert(Evaluation e) {
        return bindNullable(db.sql("""
                INSERT INTO evaluations (id, version_number, organization_id, enrollment_id, lesson_id, student_id,
                    instructor_id, vehicle_knowledge, traffic, parking, observations, evaluated_at)
                VALUES (:id, :number, :org, :enrollment, :lesson, :student, :instructor, :knowledge, :traffic, :parking,
                    :observations, :at)""")
                .bind("id", e.id()).bind("number", e.versionNumber()).bind("org", e.organizationId())
                .bind("enrollment", e.enrollmentId()).bind("lesson", e.lessonId()).bind("student", e.studentId())
                .bind("instructor", e.instructorId()).bind("knowledge", e.marks().vehicleKnowledge())
                .bind("traffic", e.marks().traffic()).bind("parking", e.marks().parking())
                .bind("at", e.evaluatedAt()), "observations", e.observations(), String.class).fetch().rowsUpdated()
                .onErrorMap(DataIntegrityViolationException.class, error -> DomainException.conflict(
                        "EVALUATION_ALREADY_EXISTS", "Cette séance a déjà été évaluée, ou vient d'être rectifiée."))
                .thenReturn(e);
    }

    @Override
    public Mono<Evaluation> find(UUID id) {
        return db.sql("SELECT * FROM evaluations WHERE id = :id ORDER BY version_number DESC LIMIT 1").bind("id", id)
                .map(EvaluationRepositoryAdapter::map).one();
    }

    @Override
    public Mono<Page<Evaluation>> byEnrollment(UUID enrollmentId, int page, int size) {
        return db.sql("SELECT count(DISTINCT id) FROM evaluations WHERE enrollment_id = :id").bind("id", enrollmentId)
                .mapValue(Long.class).one()
                .flatMap(total -> db.sql("""
                        SELECT * FROM (SELECT DISTINCT ON (e.id) e.*, l.starts_at FROM evaluations e
                            JOIN lessons l ON l.id = e.lesson_id WHERE e.enrollment_id = :id
                            ORDER BY e.id, e.version_number DESC) latest
                        ORDER BY starts_at DESC, id LIMIT :size OFFSET :skip""").bind("id", enrollmentId)
                        .bind("size", size).bind("skip", (long) page * size).map(EvaluationRepositoryAdapter::map)
                        .all().collectList().map(items -> new Page<>(items, page, size, total)));
    }

    private static Evaluation map(Readable row) {
        return new Evaluation(row.get("id", UUID.class), row.get("version_number", Integer.class),
                row.get("organization_id", UUID.class), row.get("enrollment_id", UUID.class),
                row.get("lesson_id", UUID.class), row.get("student_id", UUID.class),
                row.get("instructor_id", UUID.class), new Evaluation.Marks(
                        row.get("vehicle_knowledge", BigDecimal.class), row.get("traffic", BigDecimal.class),
                        row.get("parking", BigDecimal.class)), row.get("observations", String.class),
                row.get("evaluated_at", Instant.class));
    }
}
