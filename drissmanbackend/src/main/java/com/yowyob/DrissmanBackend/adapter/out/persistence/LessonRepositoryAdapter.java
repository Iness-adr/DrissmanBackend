package com.yowyob.DrissmanBackend.adapter.out.persistence;

import static com.yowyob.DrissmanBackend.adapter.out.persistence.Sql.bindAll;
import static com.yowyob.DrissmanBackend.adapter.out.persistence.Sql.bindNullable;
import static com.yowyob.DrissmanBackend.adapter.out.persistence.Sql.name;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.out.LessonRepositoryPort;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.Lesson;
import com.yowyob.DrissmanBackend.domain.model.LessonCounts;
import com.yowyob.DrissmanBackend.domain.model.LessonStatus;
import com.yowyob.DrissmanBackend.domain.model.PersonRef;
import com.yowyob.DrissmanBackend.domain.model.ResourceKind;
import com.yowyob.DrissmanBackend.domain.model.SlotConflict;
import com.yowyob.DrissmanBackend.domain.model.TimeSlot;
import io.r2dbc.spi.Readable;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

@Repository
public class LessonRepositoryAdapter implements LessonRepositoryPort {

    /** Séance et date du signalement de l'élève pour ce créneau, s'il a prévenu. */
    private static final String SELECT = """
            SELECT lessons.*, (SELECT a.reported_at FROM absence_reports a WHERE a.lesson_id = lessons.id
                AND a.lesson_starts_at = lessons.starts_at AND a.reported_by = lessons.student_id) AS absence_reported_at
            """;

    private final DatabaseClient db;

    public LessonRepositoryAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Lesson> insert(Lesson l) {
        return write(db.sql("""
                INSERT INTO lessons (id, organization_id, site_id, enrollment_id, student_id, student_name,
                    instructor_id, instructor_name, vehicle_id, vehicle_registration, starts_at, ends_at,
                    meeting_point, status, started_at, completed_at, version)
                VALUES (:id, :org, :site, :enrollment, :student, :studentName, :instructor, :instructorName, :vehicle,
                    :registration, :startsAt, :endsAt, :meetingPoint, :status, :startedAt, :completedAt, :version)""")
                .bind("org", l.organizationId()).bind("site", l.siteId()).bind("enrollment", l.enrollmentId())
                .bind("student", l.student().id()).bind("studentName", l.student().displayName())
                .bind("meetingPoint", l.meetingPoint()), l);
    }

    @Override
    public Mono<Lesson> update(Lesson l) {
        return write(db.sql("""
                UPDATE lessons SET instructor_id = :instructor, instructor_name = :instructorName, vehicle_id = :vehicle,
                    vehicle_registration = :registration, starts_at = :startsAt, ends_at = :endsAt, status = :status,
                    started_at = :startedAt, completed_at = :completedAt,
                    version = :version
                WHERE id = :id AND version = :version - 1"""), l);
    }

    private Mono<Lesson> write(GenericExecuteSpec sql, Lesson l) {
        GenericExecuteSpec spec = sql.bind("id", l.id())
                .bind("instructor", l.instructor().id()).bind("instructorName", l.instructor().displayName())
                .bind("vehicle", l.vehicleId()).bind("registration", l.vehicleRegistration())
                .bind("startsAt", l.slot().startsAt()).bind("endsAt", l.slot().endsAt())
                .bind("status", l.status().name()).bind("version", l.version());
        spec = bindNullable(spec, "startedAt", l.startedAt(), Instant.class);
        spec = bindNullable(spec, "completedAt", l.completedAt(), Instant.class);
        return spec.fetch().rowsUpdated()
                .onErrorMap(DataIntegrityViolationException.class, e -> translate(e, l))
                .flatMap(rows -> rows == 1 ? Mono.just(l) : Mono.error(new DomainException(
                        DomainException.Kind.STALE_VERSION, "STALE_VERSION", "La séance a changé entre-temps.")));
    }

    /**
     * Le conflit peut venir d'une autre auto-école, invisible ici : on nomme la ressource occupée, sans
     * révéler l'horaire exact ni l'existence de l'autre séance.
     */
    private static Throwable translate(DataIntegrityViolationException error, Lesson l) {
        return switch (Sql.violatedConstraint(error).orElse("")) {
            case "ex_lessons_student" -> conflict(ResourceKind.STUDENT, l.student().id(), l);
            case "ex_lessons_instructor" -> conflict(ResourceKind.INSTRUCTOR, l.instructor().id(), l);
            case "ex_lessons_vehicle" -> conflict(ResourceKind.VEHICLE, l.vehicleId(), l);
            default -> error;
        };
    }

    private static DomainException conflict(ResourceKind kind, UUID id, Lesson l) {
        return DomainException.scheduleConflict(List.of(new SlotConflict(kind, id, l.slot().startsAt(),
                l.slot().endsAt())));
    }

    @Override
    public Mono<Lesson> find(UUID id) {
        return db.sql(SELECT + "FROM lessons WHERE id = :id").bind("id", id).map(LessonRepositoryAdapter::map).one();
    }

    @Override
    public Mono<Lesson> findForUpdate(UUID id) {
        return db.sql(SELECT + "FROM lessons WHERE id = :id FOR UPDATE").bind("id", id)
                .map(LessonRepositoryAdapter::map).one();
    }

    @Override
    public Mono<Page<Lesson>> search(Criteria c, int page, int size, boolean descending) {
        StringBuilder where = new StringBuilder(" FROM lessons WHERE true");
        Map<String, Object> values = new LinkedHashMap<>();
        add(where, values, " AND site_id = :site", "site", c.siteId());
        add(where, values, " AND (student_id = :me OR instructor_id = :me)", "me", c.participantId());
        add(where, values, " AND instructor_id = :instructor", "instructor", c.instructorId());
        add(where, values, " AND vehicle_id = :vehicle", "vehicle", c.vehicleId());
        add(where, values, " AND status = :status", "status", name(c.status()));
        add(where, values, " AND ends_at > :from", "from", c.from());
        add(where, values, " AND starts_at < :to", "to", c.to());
        String order = " ORDER BY starts_at " + (descending ? "DESC" : "ASC") + ", id LIMIT :size OFFSET :skip";
        return bindAll(db.sql("SELECT count(*)" + where), values).mapValue(Long.class).one()
                .flatMap(total -> bindAll(db.sql(SELECT + where + order), values).bind("size", size)
                        .bind("skip", (long) page * size).map(LessonRepositoryAdapter::map).all().collectList()
                        .map(items -> new Page<>(items, page, size, total)));
    }

    private static void add(StringBuilder where, Map<String, Object> values, String clause, String key, Object value) {
        if (value == null) return;
        where.append(clause);
        values.put(key, value);
    }

    @Override
    public Mono<List<Lesson>> plannedDuring(ResourceKind kind, UUID resourceId, TimeSlot slot) {
        String column = switch (kind) {
            case STUDENT -> "student_id";
            case INSTRUCTOR -> "instructor_id";
            case VEHICLE -> "vehicle_id";
        };
        return db.sql(SELECT + "FROM lessons WHERE status = 'PLANNED' AND " + column
                        + " = :id AND starts_at < :to AND ends_at > :from ORDER BY starts_at")
                .bind("id", resourceId).bind("from", slot.startsAt()).bind("to", slot.endsAt())
                .map(LessonRepositoryAdapter::map).all().collectList();
    }

    @Override
    public Mono<Map<LessonStatus, Integer>> minutesByStatus(UUID enrollmentId) {
        return db.sql("""
                SELECT status, (sum(extract(epoch FROM ends_at - starts_at)) / 60)::int AS minutes
                FROM lessons WHERE enrollment_id = :id GROUP BY status""").bind("id", enrollmentId)
                .map(row -> Map.entry(LessonStatus.valueOf(row.get("status", String.class)),
                        row.get("minutes", Integer.class)))
                .all().collectMap(Map.Entry::getKey, Map.Entry::getValue);
    }

    @Override
    public Mono<LessonCounts> counts(UUID enrollmentId) {
        return db.sql("""
                SELECT count(*) FILTER (WHERE status IN ('PLANNED', 'IN_PROGRESS'))::int AS planned,
                    count(*) FILTER (WHERE status = 'COMPLETED')::int AS completed,
                    count(*) FILTER (WHERE status = 'ABSENT' OR (status = 'CANCELLED' AND reported))::int AS absences,
                    count(*) FILTER (WHERE status IN ('ABSENT', 'CANCELLED') AND reported)::int AS reported
                FROM (SELECT status, EXISTS (SELECT 1 FROM absence_reports a WHERE a.lesson_id = l.id
                        AND a.lesson_starts_at = l.starts_at AND a.reported_by = l.student_id) AS reported
                    FROM lessons l WHERE enrollment_id = :id) s""").bind("id", enrollmentId)
                .map(row -> new LessonCounts(row.get("planned", Integer.class), row.get("completed", Integer.class),
                        row.get("absences", Integer.class), row.get("reported", Integer.class))).one();
    }

    @Override
    public Mono<Boolean> teaches(UUID instructorId, UUID enrollmentId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM lessons WHERE enrollment_id = :enrollment"
                        + " AND instructor_id = :instructor)").bind("enrollment", enrollmentId)
                .bind("instructor", instructorId).mapValue(Boolean.class).one();
    }

    @Override
    public Mono<Long> cancelPlanned(UUID enrollmentId) {
        return db.sql("UPDATE lessons SET status = 'CANCELLED', version = version + 1"
                        + " WHERE enrollment_id = :id AND status = 'PLANNED'").bind("id", enrollmentId)
                .fetch().rowsUpdated();
    }

    private static Lesson map(Readable row) {
        return new Lesson(row.get("id", UUID.class), row.get("organization_id", UUID.class),
                row.get("site_id", UUID.class), row.get("enrollment_id", UUID.class),
                new PersonRef(row.get("student_id", UUID.class), row.get("student_name", String.class)),
                new PersonRef(row.get("instructor_id", UUID.class), row.get("instructor_name", String.class)),
                row.get("vehicle_id", UUID.class), row.get("vehicle_registration", String.class),
                new TimeSlot(row.get("starts_at", Instant.class), row.get("ends_at", Instant.class)),
                row.get("meeting_point", String.class), LessonStatus.valueOf(row.get("status", String.class)),
                row.get("started_at", Instant.class),
                row.get("completed_at", Instant.class), row.get("absence_reported_at", Instant.class),
                row.get("version", Integer.class));
    }
}
