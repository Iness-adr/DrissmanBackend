package com.yowyob.DrissmanBackend.adapter.out.persistence;

import static com.yowyob.DrissmanBackend.adapter.out.persistence.Sql.bindNullable;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.out.EnrollmentPort;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.DueInstallment;
import com.yowyob.DrissmanBackend.domain.model.Enrollment;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentStatus;
import com.yowyob.DrissmanBackend.domain.model.FileStatus;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.PersonRef;
import com.yowyob.DrissmanBackend.domain.model.QuotaMovement;
import io.r2dbc.spi.Readable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
public class EnrollmentAdapter implements EnrollmentPort {

    private final DatabaseClient db;

    public EnrollmentAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Enrollment> insert(Enrollment e) {
        return write(db.sql("""
                INSERT INTO enrollments (id, organization_id, site_id, offer_version_id, quote_id, student_id,
                    student_name, licence_category, status, file_status, file_decision_reason, instructor_id,
                    instructor_name, seat_held, terms_version, created_at, submitted_at, activated_at)
                VALUES (:id, :org, :site, :offer, :quote, :student, :studentName, :category, :status, :file, :reason,
                    :instructor, :instructorName, :seat, :terms, :created, :submitted, :activated)""")
                .bind("org", e.organizationId()).bind("site", e.siteId()).bind("offer", e.offerVersionId())
                .bind("quote", e.quoteId()).bind("student", e.student().id())
                .bind("studentName", e.student().displayName()).bind("category", e.licenceCategory().name())
                .bind("created", e.createdAt()), e);
    }

    @Override
    public Mono<Enrollment> update(Enrollment e) {
        return write(db.sql("""
                UPDATE enrollments SET status = :status, file_status = :file, file_decision_reason = :reason,
                    instructor_id = :instructor, instructor_name = :instructorName, seat_held = :seat,
                    terms_version = :terms, submitted_at = :submitted, activated_at = :activated
                WHERE id = :id"""), e);
    }

    private static Mono<Enrollment> write(GenericExecuteSpec sql, Enrollment e) {
        PersonRef instructor = e.instructor();
        GenericExecuteSpec spec = sql.bind("id", e.id()).bind("status", e.status().name())
                .bind("file", e.fileStatus().name()).bind("seat", e.seatHeld());
        spec = bindNullable(spec, "reason", e.fileDecisionReason(), String.class);
        spec = bindNullable(spec, "instructor", instructor == null ? null : instructor.id(), UUID.class);
        spec = bindNullable(spec, "instructorName", instructor == null ? null : instructor.displayName(), String.class);
        spec = bindNullable(spec, "terms", e.termsVersion(), String.class);
        spec = bindNullable(spec, "submitted", e.submittedAt(), Instant.class);
        spec = bindNullable(spec, "activated", e.activatedAt(), Instant.class);
        return spec.fetch().rowsUpdated()
                .onErrorMap(DataIntegrityViolationException.class, error -> switch (Sql.violatedConstraint(error)
                        .orElse("")) {
                    case "uq_enrollments_active" -> DomainException.conflict("ENROLLMENT_ALREADY_ACTIVE",
                            "Vous avez déjà une inscription active ou en cours de paiement pour ce permis.");
                    case "enrollments_quote_id_key" -> DomainException.conflict("QUOTE_ALREADY_USED",
                            "Ce devis a déjà servi à ouvrir une inscription.");
                    default -> error;
                })
                .thenReturn(e);
    }

    @Override
    public Mono<Enrollment> find(UUID id) {
        return db.sql("SELECT * FROM enrollments WHERE id = :id").bind("id", id).map(EnrollmentAdapter::map).one();
    }

    @Override
    public Mono<Enrollment> findForUpdate(UUID id) {
        return db.sql("SELECT * FROM enrollments WHERE id = :id FOR UPDATE").bind("id", id)
                .map(EnrollmentAdapter::map).one();
    }

    @Override
    public Mono<Page<Enrollment>> search(UUID studentId, UUID siteId, EnrollmentStatus status, FileStatus fileStatus,
            int page, int size) {
        String from = " FROM enrollments WHERE (CAST(:student AS uuid) IS NULL OR student_id = :student)"
                + " AND (CAST(:site AS uuid) IS NULL OR site_id = :site)"
                + " AND (CAST(:status AS varchar) IS NULL OR status = :status)"
                + " AND (CAST(:file AS varchar) IS NULL OR file_status = :file)";
        return criteria(db.sql("SELECT count(*)" + from), studentId, siteId, status, fileStatus).mapValue(Long.class)
                .one().flatMap(total -> criteria(db.sql("SELECT *" + from
                                + " ORDER BY created_at DESC, id LIMIT :size OFFSET :skip"), studentId, siteId, status,
                        fileStatus).bind("size", size).bind("skip", (long) page * size).map(EnrollmentAdapter::map)
                        .all().collectList().map(items -> new Page<>(items, page, size, total)));
    }

    private static GenericExecuteSpec criteria(GenericExecuteSpec sql, UUID studentId, UUID siteId,
            EnrollmentStatus status, FileStatus fileStatus) {
        GenericExecuteSpec spec = bindNullable(sql, "student", studentId, UUID.class);
        spec = bindNullable(spec, "site", siteId, UUID.class);
        spec = bindNullable(spec, "status", Sql.name(status), String.class);
        return bindNullable(spec, "file", Sql.name(fileStatus), String.class);
    }

    private static Enrollment map(Readable row) {
        UUID instructor = row.get("instructor_id", UUID.class);
        return new Enrollment(row.get("id", UUID.class), row.get("organization_id", UUID.class),
                row.get("site_id", UUID.class), row.get("offer_version_id", UUID.class),
                row.get("quote_id", UUID.class),
                new PersonRef(row.get("student_id", UUID.class), row.get("student_name", String.class)),
                LicenceCode.valueOf(row.get("licence_category", String.class)),
                EnrollmentStatus.valueOf(row.get("status", String.class)),
                FileStatus.valueOf(row.get("file_status", String.class)),
                row.get("file_decision_reason", String.class),
                instructor == null ? null : new PersonRef(instructor, row.get("instructor_name", String.class)),
                row.get("seat_held", Boolean.class), row.get("terms_version", String.class),
                row.get("created_at", Instant.class), row.get("submitted_at", Instant.class),
                row.get("activated_at", Instant.class));
    }

    // ---------------------------------------------------------------- échéances

    @Override
    public Mono<Void> insertInstallments(Enrollment e, List<DueInstallment> installments) {
        return Flux.fromIterable(installments).concatMap(i -> db.sql("""
                        INSERT INTO installments (id, organization_id, enrollment_id, student_id, rank, amount, due_date)
                        VALUES (:id, :org, :enrollment, :student, :rank, :amount, :due)""")
                .bind("id", i.id()).bind("org", e.organizationId()).bind("enrollment", e.id())
                .bind("student", e.student().id()).bind("rank", i.rank()).bind("amount", i.amount())
                .bind("due", i.dueDate()).fetch().rowsUpdated()).then();
    }

    @Override
    public Mono<List<DueInstallment>> installments(UUID enrollmentId) {
        return db.sql("SELECT * FROM installments WHERE enrollment_id = :id ORDER BY rank").bind("id", enrollmentId)
                .map(row -> new DueInstallment(row.get("id", UUID.class), row.get("rank", Integer.class),
                        row.get("amount", Long.class), row.get("due_date", LocalDate.class),
                        row.get("paid_at", Instant.class))).all().collectList();
    }

    // ---------------------------------------------------------------- minutes

    @Override
    public Mono<List<QuotaMovement>> movements(UUID enrollmentId) {
        return db.sql("SELECT * FROM quota_movements WHERE enrollment_id = :id ORDER BY created_at, id")
                .bind("id", enrollmentId)
                .map(row -> new QuotaMovement(row.get("id", UUID.class),
                        QuotaMovement.Type.valueOf(row.get("type", String.class)),
                        QuotaMovement.Training.valueOf(row.get("training", String.class)),
                        row.get("minutes", Integer.class), row.get("lesson_id", UUID.class),
                        row.get("created_at", Instant.class))).all().collectList();
    }

    @Override
    public Mono<Void> record(Enrollment e, QuotaMovement m) {
        return bindNullable(db.sql("""
                        INSERT INTO quota_movements (id, organization_id, enrollment_id, student_id, training, type,
                            minutes, lesson_id, created_at)
                        VALUES (:id, :org, :enrollment, :student, :training, :type, :minutes, :lesson, :at)""")
                        .bind("id", m.id()).bind("org", e.organizationId()).bind("enrollment", e.id())
                        .bind("student", e.student().id()).bind("training", m.training().name())
                        .bind("type", m.type().name()).bind("minutes", m.minutes()).bind("at", m.createdAt()),
                "lesson", m.lessonId(), UUID.class).fetch().rowsUpdated().then();
    }
}
