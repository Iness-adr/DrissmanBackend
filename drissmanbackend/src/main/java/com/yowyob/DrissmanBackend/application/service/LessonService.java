package com.yowyob.DrissmanBackend.application.service;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.ConsultLessonsUseCase;
import com.yowyob.DrissmanBackend.application.port.in.ExecuteLessonsUseCase;
import com.yowyob.DrissmanBackend.application.port.in.PlanLessonsUseCase;
import com.yowyob.DrissmanBackend.application.port.out.AuditPort;
import com.yowyob.DrissmanBackend.application.port.out.EnrollmentPort;
import com.yowyob.DrissmanBackend.application.port.out.LessonRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.LessonRepositoryPort.Criteria;
import com.yowyob.DrissmanBackend.application.port.out.ScheduleRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.StaffDirectoryPort;
import com.yowyob.DrissmanBackend.application.port.out.StaffDirectoryPort.StaffMember;
import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import com.yowyob.DrissmanBackend.application.port.out.VehicleRepositoryPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.application.security.EnrollmentAccess;
import com.yowyob.DrissmanBackend.application.security.Permission;
import com.yowyob.DrissmanBackend.application.security.SiteAccess;
import com.yowyob.DrissmanBackend.domain.model.AvailableSlot;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.Enrollment;
import com.yowyob.DrissmanBackend.domain.model.Lesson;
import com.yowyob.DrissmanBackend.domain.model.LessonStatus;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.PersonRef;
import com.yowyob.DrissmanBackend.domain.model.QuotaBalance;
import com.yowyob.DrissmanBackend.domain.model.QuotaMovement;
import com.yowyob.DrissmanBackend.domain.model.SlotFinder;
import com.yowyob.DrissmanBackend.domain.model.TimeSlot;
import com.yowyob.DrissmanBackend.domain.model.Vehicle;
import com.yowyob.DrissmanBackend.domain.model.WeeklySlot;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
public class LessonService implements PlanLessonsUseCase, ExecuteLessonsUseCase, ConsultLessonsUseCase {

    private static final Duration MAX_WINDOW = Duration.ofDays(31);
    private static final int MAX_SLOTS = 50;
    private static final int ALTERNATIVES = 3;

    private final SiteAccess access;
    private final EnrollmentAccess enrollmentAccess;
    private final TransactionPort transaction;
    private final IdempotencyGuard idempotency;
    private final LessonRepositoryPort lessons;
    private final ScheduleRepositoryPort schedule;
    private final VehicleRepositoryPort vehicles;
    private final EnrollmentPort enrollments;
    private final StaffDirectoryPort staff;
    private final InstructorRules instructors;
    private final AuditPort audit;
    private final Clock clock;

    public LessonService(SiteAccess access, EnrollmentAccess enrollmentAccess, TransactionPort transaction,
            IdempotencyGuard idempotency,
            LessonRepositoryPort lessons, ScheduleRepositoryPort schedule, VehicleRepositoryPort vehicles,
            EnrollmentPort enrollments, StaffDirectoryPort staff, InstructorRules instructors, AuditPort audit,
            Clock clock) {
        this.access = access;
        this.enrollmentAccess = enrollmentAccess;
        this.transaction = transaction;
        this.idempotency = idempotency;
        this.lessons = lessons;
        this.schedule = schedule;
        this.vehicles = vehicles;
        this.enrollments = enrollments;
        this.staff = staff;
        this.instructors = instructors;
        this.audit = audit;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- planification

    @Override
    public Mono<Lesson> plan(AuthenticatedUser user, UUID key, PlanCommand command) {
        return access.require(user, command.siteId(), Permission.LESSON_PLAN)
                // Appel Kernel avant la transaction : aucun verrou n'attend le réseau.
                .then(Mono.defer(() -> instructors.at(user, command.siteId(), command.instructorId())))
                .flatMap(instructor -> transaction.execute(user, () -> idempotency.once(user.userId(), key,
                        List.of("plan", command), this::load, Lesson::id,
                        () -> createLesson(user, command, instructor))))
                .onErrorResume(DomainException.class, error -> withAlternatives(user, error, new SlotQuery(
                        command.siteId(), command.enrollmentId(), searchWindow(command.slot()),
                        command.slot().minutes(), command.instructorId(), null)));
    }

    private Mono<Lesson> createLesson(AuthenticatedUser user, PlanCommand command, PersonRef instructor) {
        return enrollmentAt(command.siteId(), command.enrollmentId())
                // Le verrou sur l'inscription protège aussi le calcul des minutes disponibles.
                .flatMap(enrollment -> schedule.lock(List.of(enrollment.id(), enrollment.student().id(),
                        command.instructorId(), command.vehicleId())).thenReturn(enrollment))
                .flatMap(enrollment -> vehicleAt(command.siteId(), command.vehicleId())
                        .flatMap(vehicle -> instructors.requireQualified(enrollment, command.instructorId())
                                .then(Mono.fromSupplier(() -> Lesson.plan(enrollment, instructor, vehicle,
                                        command.slot(), command.meetingPoint(), clock.instant())))))
                .flatMap(lesson -> requireQuota(lesson.enrollmentId(), lesson.slot().minutes())
                        .then(Mono.defer(() -> requireFree(lesson, null)))
                        .then(Mono.defer(() -> lessons.insert(lesson))))
                .flatMap(lesson -> audited(user, "GERANT", "LESSON_PLANNED", null, null, lesson));
    }

    @Override
    public Mono<Lesson> reschedule(AuthenticatedUser user, UUID key, RescheduleCommand command) {
        return visible(user, command.lessonId())
                .flatMap(current -> access.require(user, current.siteId(), Permission.LESSON_PLAN)
                        .then(Mono.defer(() -> instructors.at(user, current.siteId(), command.instructorId())))
                        .flatMap(instructor -> transaction.execute(user, () -> idempotency.once(user.userId(), key,
                                List.of("reschedule", command), this::load, Lesson::id,
                                () -> moveLesson(user, command, instructor))))
                        .onErrorResume(DomainException.class, error -> withAlternatives(user, error, new SlotQuery(
                                current.siteId(), current.enrollmentId(), searchWindow(command.slot()),
                                command.slot().minutes(), command.instructorId(), null))));
    }

    private Mono<Lesson> moveLesson(AuthenticatedUser user, RescheduleCommand command, PersonRef instructor) {
        return locked(command.lessonId(), command.expectedVersion())
                .flatMap(before -> schedule.lock(List.of(before.enrollmentId(), before.student().id(),
                        command.instructorId(), command.vehicleId())).thenReturn(before))
                .flatMap(before -> Mono.zip(enrollment(before.enrollmentId()),
                                vehicleAt(before.siteId(), command.vehicleId()))
                        .flatMap(found -> {
                            found.getT1().requireActive();
                            found.getT2().requireCompatible(found.getT1().licenceCategory());
                            Lesson after = before.reschedule(instructor, found.getT2(), command.slot(),
                                    clock.instant());
                            return instructors.requireQualified(found.getT1(), command.instructorId())
                                    // La séance déplacée rend d'abord ses propres minutes.
                                    .then(Mono.defer(() -> requireQuota(before.enrollmentId(),
                                            after.slot().minutes() - before.slot().minutes())))
                                    .then(Mono.defer(() -> requireFree(after, before.id())))
                                    .then(Mono.defer(() -> lessons.update(after)));
                        })
                        .flatMap(after -> audited(user, "GERANT", "LESSON_RESCHEDULED", command.reason(), before,
                                after)));
    }

    @Override
    public Mono<Lesson> cancel(AuthenticatedUser user, UUID lessonId, int expectedVersion, String reason) {
        return visible(user, lessonId)
                .flatMap(current -> access.require(user, current.siteId(), Permission.LESSON_PLAN))
                .then(Mono.defer(() -> transaction.execute(user, () -> locked(lessonId, expectedVersion)
                        .flatMap(before -> lessons.update(before.cancel())
                                .flatMap(after -> audited(user, "GERANT", "LESSON_CANCELLED", reason, before,
                                        after))))));
    }

    @Override
    public Mono<List<AvailableSlot>> searchSlots(AuthenticatedUser user, SlotQuery query) {
        if (Duration.between(query.window().startsAt(), query.window().endsAt()).compareTo(MAX_WINDOW) > 0) {
            return Mono.error(new DomainException(DomainException.Kind.INVALID, "SEARCH_WINDOW_TOO_LONG",
                    "La recherche est limitée à 31 jours."));
        }
        return access.require(user, query.siteId(), Permission.LESSON_PLAN)
                .then(Mono.defer(() -> findSlots(user, query, MAX_SLOTS)));
    }

    private Mono<List<AvailableSlot>> findSlots(AuthenticatedUser user, SlotQuery query, int limit) {
        Instant now = clock.instant();
        long remaining = Duration.between(now, query.window().endsAt()).toMinutes();
        if (remaining < 1) return Mono.just(List.of());
        // On ne propose jamais un créneau déjà passé.
        TimeSlot window = query.window().startsAt().isAfter(now) ? query.window() : new TimeSlot(
                query.window().endsAt().minus(Duration.ofMinutes(remaining)), query.window().endsAt());
        return staff.activeMembers(user).flatMap(members -> transaction.execute(user, () -> Mono.zip(
                        enrollmentAt(query.siteId(), query.enrollmentId()),
                        schedule.availabilityAt(query.siteId()),
                        schedule.instructorLicences(user.organizationId()),
                        vehicles.findBySite(query.siteId()))
                .flatMap(data -> {
                    LicenceCode category = data.getT1().licenceCategory();
                    Map<PersonRef, List<WeeklySlot>> instructors = new LinkedHashMap<>();
                    for (StaffMember member : members) {
                        if (member.worksAt(query.siteId())
                                && (query.instructorId() == null || query.instructorId().equals(member.userId()))
                                && data.getT3().getOrDefault(member.userId(), Set.of()).contains(category)) {
                            instructors.put(new PersonRef(member.userId(), member.displayName()),
                                    data.getT2().getOrDefault(member.userId(), List.of()));
                        }
                    }
                    List<UUID> compatible = data.getT4().stream()
                            .filter(v -> query.vehicleId() == null || query.vehicleId().equals(v.id()))
                            .filter(v -> v.licenceCategories().contains(category)).map(Vehicle::id).toList();
                    UUID studentId = data.getT1().student().id();
                    List<UUID> resources = new ArrayList<>(compatible);
                    resources.add(studentId);
                    instructors.keySet().forEach(i -> resources.add(i.id()));
                    return schedule.busy(resources, window).map(busy -> SlotFinder.find(studentId, instructors,
                            compatible, busy, window, query.minutes(), limit));
                })));
    }

    /** RM-007 : un conflit est rejeté avec des propositions. Leur recherche ne masque jamais le refus. */
    private Mono<Lesson> withAlternatives(AuthenticatedUser user, DomainException error, SlotQuery query) {
        if (!"SCHEDULE_CONFLICT".equals(error.code())) return Mono.error(error);
        return findSlots(user, query, ALTERNATIVES).onErrorReturn(List.of())
                .flatMap(slots -> Mono.error(error.withAlternatives(slots)));
    }

    private static TimeSlot searchWindow(TimeSlot wanted) {
        return new TimeSlot(wanted.startsAt(), wanted.startsAt().plus(Duration.ofDays(7)));
    }

    // ---------------------------------------------------------------- exécution

    @Override
    public Mono<Lesson> start(AuthenticatedUser user, UUID key, UUID lessonId, Instant at) {
        return transition(user, key, lessonId, at, "LESSON_STARTED", (l, now) -> l.start(at, now));
    }

    @Override
    public Mono<Lesson> complete(AuthenticatedUser user, UUID key, UUID lessonId, Instant at) {
        return transition(user, key, lessonId, at, "LESSON_COMPLETED",
                (l, now) -> l.complete(at, now));
    }

    @Override
    public Mono<Lesson> declareNoShow(AuthenticatedUser user, UUID key, UUID lessonId, Instant at) {
        return transition(user, key, lessonId, at, "LESSON_NO_SHOW", (l, now) -> l.declareNoShow(at, now));
    }

    private Mono<Lesson> transition(AuthenticatedUser user, UUID key, UUID lessonId, Instant at, String action,
            BiFunction<Lesson, Instant, Lesson> change) {
        return transaction.execute(user, () -> idempotency.once(user.userId(), key, List.of(action, lessonId, at),
                this::load, Lesson::id, () -> lessons.findForUpdate(lessonId)
                        .switchIfEmpty(Mono.error(() -> DomainException.notFound("Séance")))
                        .flatMap(before -> {
                            // Seul le moniteur de la séance, et dans le contexte de son auto-école.
                            if (!user.userId().equals(before.instructor().id())
                                    || !before.organizationId().equals(user.organizationId())
                                    || !user.has(Permission.LESSON_EXECUTE)) {
                                return Mono.error(DomainException.notFound("Séance"));
                            }
                            Instant now = clock.instant();
                            return Mono.fromSupplier(() -> change.apply(before, now)).flatMap(lessons::update)
                                    .flatMap(after -> debit(after, now).thenReturn(after))
                                    .flatMap(after -> audited(user, "MONITEUR", action, null, before, after));
                        })));
    }

    private Mono<Void> debit(Lesson lesson, Instant now) {
        if (lesson.consumedMinutes() == 0) return Mono.empty();
        return enrollment(lesson.enrollmentId()).flatMap(e -> enrollments.record(e, QuotaMovement.practice(
                QuotaMovement.Type.DEBIT, lesson.consumedMinutes(), lesson.id(), now)));
    }

    // ---------------------------------------------------------------- consultation

    @Override
    public Mono<Lesson> get(AuthenticatedUser user, UUID lessonId) {
        return visible(user, lessonId);
    }

    @Override
    public Mono<Page<Lesson>> mine(AuthenticatedUser user, Filter f) {
        return transaction.execute(user, () -> lessons.search(new Criteria(null, user.userId(), null, null,
                f.status(), f.from(), f.to()), f.page(), f.size(), f.descending()));
    }

    @Override
    public Mono<Page<Lesson>> bySite(AuthenticatedUser user, UUID siteId, Filter f) {
        return access.require(user, siteId, Permission.LESSON_READ).then(Mono.defer(() -> transaction.execute(user,
                () -> lessons.search(new Criteria(siteId, null, f.instructorId(), f.vehicleId(), f.status(), f.from(),
                        f.to()), f.page(), f.size(), f.descending()))));
    }

    @Override
    public Mono<Quotas> quotas(AuthenticatedUser user, UUID enrollmentId) {
        return enrollmentAccess.trainingReadable(user, enrollmentId)
                .flatMap(e -> transaction.execute(user, () -> Mono.zip(enrollments.movements(e.id()),
                        lessons.minutesByStatus(e.id()), lessons.counts(e.id()))))
                .map(data -> new Quotas(
                        QuotaBalance.of(data.getT1(), QuotaMovement.Training.THEORY, Map.of()),
                        QuotaBalance.of(data.getT1(), QuotaMovement.Training.PRACTICE, data.getT2()),
                        data.getT3(), data.getT1()));
    }

    /** Une séance hors périmètre est « introuvable » : on ne révèle pas son existence. */
    private Mono<Lesson> visible(AuthenticatedUser user, UUID lessonId) {
        return transaction.execute(user, () -> load(lessonId)).flatMap(lesson -> {
            if (user.userId().equals(lesson.student().id()) || user.userId().equals(lesson.instructor().id())) {
                return Mono.just(lesson);
            }
            return access.check(user, lesson.siteId(), Permission.LESSON_READ).flatMap(ok -> ok ? Mono.just(lesson)
                    : Mono.error(DomainException.notFound("Séance")));
        });
    }

    // ---------------------------------------------------------------- règles partagées

    private Mono<Lesson> load(UUID id) {
        return lessons.find(id).switchIfEmpty(Mono.error(() -> DomainException.notFound("Séance")));
    }

    private Mono<Lesson> locked(UUID id, int expectedVersion) {
        return lessons.findForUpdate(id).switchIfEmpty(Mono.error(() -> DomainException.notFound("Séance")))
                .flatMap(lesson -> lesson.version() == expectedVersion ? Mono.just(lesson)
                        : Mono.error(staleVersion()));
    }

    static DomainException staleVersion() {
        return new DomainException(DomainException.Kind.STALE_VERSION, "STALE_VERSION",
                "La ressource a changé depuis votre lecture : rechargez-la.");
    }

    private Mono<Enrollment> enrollment(UUID id) {
        return enrollments.find(id).switchIfEmpty(Mono.error(() -> DomainException.notFound("Inscription")));
    }

    private Mono<Enrollment> enrollmentAt(UUID siteId, UUID id) {
        return enrollments.find(id).filter(e -> e.siteId().equals(siteId))
                .switchIfEmpty(Mono.error(() -> DomainException.notFound("Inscription")));
    }

    private Mono<Vehicle> vehicleAt(UUID siteId, UUID id) {
        return vehicles.find(id).filter(v -> v.siteId().equals(siteId))
                .switchIfEmpty(Mono.error(() -> DomainException.notFound("Véhicule")));
    }

    private Mono<Void> requireQuota(UUID enrollmentId, int extraMinutes) {
        if (extraMinutes <= 0) return Mono.empty();
        return Mono.zip(enrollments.movements(enrollmentId), lessons.minutesByStatus(enrollmentId))
                .doOnNext(data -> QuotaBalance.of(data.getT1(), QuotaMovement.Training.PRACTICE, data.getT2())
                        .requireSchedulable(extraMinutes)).then();
    }

    private Mono<Void> requireFree(Lesson lesson, UUID ignoredLessonId) {
        return schedule.conflicts(lesson.student().id(), lesson.instructor().id(), lesson.vehicleId(), lesson.slot(),
                ignoredLessonId).flatMap(found -> found.isEmpty() ? Mono.empty()
                        : Mono.error(DomainException.scheduleConflict(found)));
    }

    private Mono<Lesson> audited(AuthenticatedUser user, String role, String action, String reason, Lesson before,
            Lesson after) {
        return audit.record(new AuditPort.Entry(user, role, after.organizationId(), action, "LESSON", after.id(),
                reason, before, after)).thenReturn(after);
    }
}
