package com.yowyob.DrissmanBackend.adapter.in.web;

import static com.yowyob.DrissmanBackend.adapter.in.web.WebRequests.descending;
import static com.yowyob.DrissmanBackend.adapter.in.web.WebRequests.version;

import com.yowyob.DrissmanBackend.adapter.in.web.ApiViews.LessonView;
import com.yowyob.DrissmanBackend.adapter.in.web.ApiViews.QuotasView;
import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.ConsultLessonsUseCase;
import com.yowyob.DrissmanBackend.application.port.in.ConsultLessonsUseCase.Filter;
import com.yowyob.DrissmanBackend.application.port.in.ExecuteLessonsUseCase;
import com.yowyob.DrissmanBackend.application.port.in.PlanLessonsUseCase;
import com.yowyob.DrissmanBackend.application.port.in.PlanLessonsUseCase.PlanCommand;
import com.yowyob.DrissmanBackend.application.port.in.PlanLessonsUseCase.RescheduleCommand;
import com.yowyob.DrissmanBackend.application.port.in.PlanLessonsUseCase.SlotQuery;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.AvailableSlot;
import com.yowyob.DrissmanBackend.domain.model.LessonStatus;
import com.yowyob.DrissmanBackend.domain.model.TimeSlot;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1")
public class LessonController {

    private static final String KEY = "Idempotency-Key";

    private final PlanLessonsUseCase planning;
    private final ExecuteLessonsUseCase execution;
    private final ConsultLessonsUseCase consultation;

    public LessonController(PlanLessonsUseCase planning, ExecuteLessonsUseCase execution,
            ConsultLessonsUseCase consultation) {
        this.planning = planning;
        this.execution = execution;
        this.consultation = consultation;
    }

    @GetMapping("/sites/{siteId}/available-slots")
    public Mono<List<AvailableSlot>> searchSlots(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @RequestParam UUID enrollmentId, @RequestParam @DateTimeFormat(iso = ISO.DATE_TIME) Instant from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE_TIME) Instant to,
            @RequestParam @Min(1) @Max(1440) int durationMinutes, @RequestParam(required = false) UUID instructorId,
            @RequestParam(required = false) UUID vehicleId) {
        return planning.searchSlots(user, new SlotQuery(siteId, enrollmentId, new TimeSlot(from, to),
                durationMinutes, instructorId, vehicleId));
    }

    @PostMapping("/sites/{siteId}/lessons")
    public Mono<ResponseEntity<LessonView>> plan(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @RequestHeader(KEY) UUID key, @Valid @RequestBody LessonCreate body) {
        return planning.plan(user, key, new PlanCommand(siteId, body.enrollmentId(), body.instructorId(),
                        body.vehicleId(), new TimeSlot(body.startsAt(), body.endsAt()), body.meetingPoint()))
                .map(l -> ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + l.version() + "\"")
                        .body(LessonView.of(l)));
    }

    @GetMapping("/sites/{siteId}/lessons")
    public Mono<Page<LessonView>> bySite(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @RequestParam @DateTimeFormat(iso = ISO.DATE_TIME) Instant from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) UUID instructorId, @RequestParam(required = false) UUID vehicleId,
            @RequestParam(required = false) LessonStatus status, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "startsAt") String sort) {
        return consultation.bySite(user, siteId, new Filter(instructorId, vehicleId, status, from, to, page, size,
                descending(sort))).map(found -> found.map(LessonView::of));
    }

    @GetMapping("/me/lessons")
    public Mono<Page<LessonView>> mine(@CurrentUser AuthenticatedUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) LessonStatus status, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "startsAt") String sort) {
        return consultation.mine(user, new Filter(null, null, status, from, to, page, size, descending(sort)))
                .map(found -> found.map(LessonView::of));
    }

    @GetMapping("/lessons/{lessonId}")
    public Mono<ResponseEntity<LessonView>> get(@CurrentUser AuthenticatedUser user, @PathVariable UUID lessonId) {
        return consultation.get(user, lessonId).map(WebRequests::lesson);
    }

    @PostMapping("/lessons/{lessonId}/rescheduling")
    public Mono<ResponseEntity<LessonView>> reschedule(@CurrentUser AuthenticatedUser user,
            @PathVariable UUID lessonId, @RequestHeader(KEY) UUID key, @RequestHeader("If-Match") String ifMatch,
            @Valid @RequestBody LessonReschedule body) {
        return planning.reschedule(user, key, new RescheduleCommand(lessonId, version(ifMatch), body.instructorId(),
                body.vehicleId(), new TimeSlot(body.startsAt(), body.endsAt()), body.reason()))
                .map(WebRequests::lesson);
    }

    @PostMapping("/lessons/{lessonId}/cancellation")
    public Mono<ResponseEntity<LessonView>> cancel(@CurrentUser AuthenticatedUser user, @PathVariable UUID lessonId,
            @RequestHeader("If-Match") String ifMatch, @Valid @RequestBody Reason body) {
        return planning.cancel(user, lessonId, version(ifMatch), body.reason()).map(WebRequests::lesson);
    }

    @PostMapping("/lessons/{lessonId}/start")
    public Mono<ResponseEntity<LessonView>> start(@CurrentUser AuthenticatedUser user, @PathVariable UUID lessonId,
            @RequestHeader(KEY) UUID key, @Valid @RequestBody LessonExecution body) {
        return execution.start(user, key, lessonId, body.occurredAt()).map(WebRequests::lesson);
    }

    @PostMapping("/lessons/{lessonId}/completion")
    public Mono<ResponseEntity<LessonView>> complete(@CurrentUser AuthenticatedUser user,
            @PathVariable UUID lessonId, @RequestHeader(KEY) UUID key, @Valid @RequestBody LessonExecution body) {
        return execution.complete(user, key, lessonId, body.occurredAt()).map(WebRequests::lesson);
    }

    @PostMapping("/lessons/{lessonId}/no-show")
    public Mono<ResponseEntity<LessonView>> noShow(@CurrentUser AuthenticatedUser user, @PathVariable UUID lessonId,
            @RequestHeader(KEY) UUID key, @Valid @RequestBody LessonExecution body) {
        return execution.declareNoShow(user, key, lessonId, body.occurredAt()).map(WebRequests::lesson);
    }

    @GetMapping("/enrollments/{enrollmentId}/quotas")
    public Mono<QuotasView> quotas(@CurrentUser AuthenticatedUser user, @PathVariable UUID enrollmentId) {
        return consultation.quotas(user, enrollmentId).map(QuotasView::of);
    }

    record LessonCreate(@NotNull UUID enrollmentId, @NotNull UUID instructorId, @NotNull UUID vehicleId,
            @NotNull Instant startsAt, @NotNull Instant endsAt, @NotBlank @Size(max = 300) String meetingPoint) {
    }

    record LessonReschedule(@NotNull UUID instructorId, @NotNull UUID vehicleId, @NotNull Instant startsAt,
            @NotNull Instant endsAt, @NotBlank @Size(min = 3, max = 1000) String reason) {
    }

    record LessonExecution(@NotNull Instant occurredAt) {
    }

    record Reason(@NotBlank @Size(min = 3, max = 1000) String reason) {
    }
}
