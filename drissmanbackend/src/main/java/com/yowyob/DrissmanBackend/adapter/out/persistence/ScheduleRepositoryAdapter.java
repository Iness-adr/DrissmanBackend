package com.yowyob.DrissmanBackend.adapter.out.persistence;

import com.yowyob.DrissmanBackend.application.port.out.ScheduleRepositoryPort;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.ResourceKind;
import com.yowyob.DrissmanBackend.domain.model.SlotConflict;
import com.yowyob.DrissmanBackend.domain.model.TimeSlot;
import com.yowyob.DrissmanBackend.domain.model.Unavailability;
import com.yowyob.DrissmanBackend.domain.model.WeeklySlot;
import io.r2dbc.spi.Readable;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
public class ScheduleRepositoryAdapter implements ScheduleRepositoryPort {

    /** Tout ce qui occupe une ressource. Une séance annulée ou manquée libère le créneau. */
    private static final String OCCUPATION = """
            SELECT 'STUDENT' AS kind, student_id AS resource, id, starts_at, ends_at FROM lessons WHERE status IN %1$s
            UNION ALL
            SELECT 'INSTRUCTOR', instructor_id, id, starts_at, ends_at FROM lessons WHERE status IN %1$s
            UNION ALL
            SELECT 'VEHICLE', vehicle_id, id, starts_at, ends_at FROM lessons WHERE status IN %1$s
            UNION ALL
            SELECT resource_type, resource_id, id, starts_at, ends_at FROM unavailabilities WHERE cancelled_at IS NULL
            """.formatted("('PLANNED', 'IN_PROGRESS', 'COMPLETED')");

    private final DatabaseClient db;

    public ScheduleRepositoryAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Void> lock(Collection<UUID> resourceIds) {
        // Toujours dans le même ordre : deux transactions ne peuvent pas s'attendre mutuellement.
        return Flux.fromIterable(resourceIds.stream().distinct().sorted().toList())
                .concatMap(id -> db.sql("SELECT pg_advisory_xact_lock(hashtextextended(:id, 0))")
                        .bind("id", id.toString()).fetch().rowsUpdated())
                .then();
    }

    @Override
    public Mono<List<SlotConflict>> conflicts(UUID studentId, UUID instructorId, UUID vehicleId, TimeSlot slot,
            UUID ignoredLessonId) {
        return Sql.bindNullable(db.sql("SELECT kind, resource, starts_at, ends_at FROM (" + OCCUPATION + """
                        ) o WHERE starts_at < :to AND ends_at > :from AND (CAST(:ignored AS uuid) IS NULL OR id <> :ignored)
                        AND ((kind = 'STUDENT' AND resource = :student)
                            OR (kind = 'INSTRUCTOR' AND resource = :instructor)
                            OR (kind = 'VEHICLE' AND resource = :vehicle)) ORDER BY kind, starts_at""")
                        .bind("from", slot.startsAt()).bind("to", slot.endsAt()).bind("student", studentId)
                        .bind("instructor", instructorId).bind("vehicle", vehicleId), "ignored", ignoredLessonId,
                        UUID.class)
                .map(row -> new SlotConflict(ResourceKind.valueOf(row.get("kind", String.class)),
                        row.get("resource", UUID.class), row.get("starts_at", Instant.class),
                        row.get("ends_at", Instant.class)))
                .all().collectList();
    }

    @Override
    public Mono<Map<UUID, List<TimeSlot>>> busy(Collection<UUID> resourceIds, TimeSlot window) {
        return db.sql("SELECT resource, starts_at, ends_at FROM (" + OCCUPATION
                        + ") o WHERE starts_at < :to AND ends_at > :from AND resource = ANY(:ids)")
                .bind("from", window.startsAt()).bind("to", window.endsAt())
                .bind("ids", resourceIds.toArray(UUID[]::new))
                .map(row -> Map.entry(row.get("resource", UUID.class),
                        new TimeSlot(row.get("starts_at", Instant.class), row.get("ends_at", Instant.class))))
                .all().collectList().map(ScheduleRepositoryAdapter::group);
    }

    @Override
    public Mono<Unavailability> insert(Unavailability u) {
        return db.sql("""
                INSERT INTO unavailabilities (id, organization_id, resource_type, resource_id, starts_at, ends_at, reason)
                VALUES (:id, :org, :type, :resource, :startsAt, :endsAt, :reason)""")
                .bind("id", u.id()).bind("org", u.organizationId()).bind("type", u.resourceType().name())
                .bind("resource", u.resourceId()).bind("startsAt", u.slot().startsAt())
                .bind("endsAt", u.slot().endsAt()).bind("reason", u.reason())
                .fetch().rowsUpdated().thenReturn(u);
    }

    @Override
    public Mono<Unavailability> findUnavailability(UUID id) {
        return db.sql("SELECT * FROM unavailabilities WHERE id = :id AND cancelled_at IS NULL").bind("id", id)
                .map(row -> new Unavailability(row.get("id", UUID.class), row.get("organization_id", UUID.class),
                        ResourceKind.valueOf(row.get("resource_type", String.class)),
                        row.get("resource_id", UUID.class),
                        new TimeSlot(row.get("starts_at", Instant.class), row.get("ends_at", Instant.class)),
                        row.get("reason", String.class))).one();
    }

    @Override
    public Mono<Void> cancelUnavailability(UUID id) {
        return db.sql("UPDATE unavailabilities SET cancelled_at = now() WHERE id = :id").bind("id", id)
                .fetch().rowsUpdated().then();
    }

    @Override
    public Mono<Map<UUID, List<WeeklySlot>>> availabilityAt(UUID siteId) {
        return db.sql("SELECT instructor_id AS owner, day_of_week, starts_at, ends_at FROM instructor_availability"
                        + " WHERE site_id = :id").bind("id", siteId).map(ScheduleRepositoryAdapter::weekly).all()
                .collectList().map(ScheduleRepositoryAdapter::group);
    }

    @Override
    public Mono<Map<UUID, List<WeeklySlot>>> availabilityBySite(UUID instructorId) {
        return db.sql("SELECT site_id AS owner, day_of_week, starts_at, ends_at FROM instructor_availability"
                        + " WHERE instructor_id = :id ORDER BY starts_at").bind("id", instructorId)
                .map(ScheduleRepositoryAdapter::weekly).all().collectList().map(ScheduleRepositoryAdapter::group);
    }

    private static Map.Entry<UUID, WeeklySlot> weekly(Readable row) {
        return Map.entry(row.get("owner", UUID.class), new WeeklySlot(
                DayOfWeek.valueOf(row.get("day_of_week", String.class)), row.get("starts_at", LocalTime.class),
                row.get("ends_at", LocalTime.class)));
    }

    private static <V> Map<UUID, List<V>> group(List<Map.Entry<UUID, V>> rows) {
        return rows.stream().collect(Collectors.groupingBy(Map.Entry::getKey,
                Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    }

    @Override
    public Mono<Void> replaceAvailability(UUID organizationId, UUID siteId, UUID instructorId, List<WeeklySlot> slots) {
        return lock(List.of(instructorId))
                .then(Mono.defer(() -> db.sql("DELETE FROM instructor_availability WHERE organization_id = :org"
                                + " AND site_id = :site AND instructor_id = :instructor")
                        .bind("org", organizationId).bind("site", siteId).bind("instructor", instructorId)
                        .fetch().rowsUpdated()))
                .thenMany(Flux.fromIterable(slots).concatMap(s -> db.sql("""
                        INSERT INTO instructor_availability (organization_id, site_id, instructor_id, day_of_week,
                            starts_at, ends_at) VALUES (:org, :site, :instructor, :day, :startsAt, :endsAt)""")
                        .bind("org", organizationId).bind("site", siteId).bind("instructor", instructorId)
                        .bind("day", s.day().name()).bind("startsAt", s.startsAt()).bind("endsAt", s.endsAt())
                        .fetch().rowsUpdated()))
                .then();
    }

    @Override
    public Mono<Map<UUID, Set<LicenceCode>>> instructorLicences(UUID organizationId) {
        return db.sql("SELECT instructor_id, licence_category FROM instructor_licences WHERE organization_id = :org")
                .bind("org", organizationId)
                .map(row -> Map.entry(row.get("instructor_id", UUID.class),
                        LicenceCode.valueOf(row.get("licence_category", String.class))))
                .all().collectList().map(rows -> rows.stream().collect(Collectors.groupingBy(Map.Entry::getKey,
                        Collectors.mapping(Map.Entry::getValue, Collectors.toSet()))));
    }

    @Override
    public Mono<Void> replaceInstructorLicences(UUID organizationId, UUID instructorId, Set<LicenceCode> licences) {
        return lock(List.of(instructorId))
                .then(Mono.defer(() -> db.sql("DELETE FROM instructor_licences WHERE organization_id = :org"
                                + " AND instructor_id = :instructor")
                        .bind("org", organizationId).bind("instructor", instructorId).fetch().rowsUpdated()))
                .thenMany(Flux.fromIterable(licences).concatMap(c -> db.sql("INSERT INTO instructor_licences"
                                + " (organization_id, instructor_id, licence_category) VALUES (:org, :instructor, :c)")
                        .bind("org", organizationId).bind("instructor", instructorId).bind("c", c.name())
                        .fetch().rowsUpdated()))
                .then();
    }
}
