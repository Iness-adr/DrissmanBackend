package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.adapter.in.web.ApiViews.AbsenceReportView;
import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.ManageAbsencesUseCase;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1")
public class AbsenceController {

    private final ManageAbsencesUseCase absences;

    public AbsenceController(ManageAbsencesUseCase absences) {
        this.absences = absences;
    }

    @PostMapping("/lessons/{lessonId}/absence-reports")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<AbsenceReportView> report(@CurrentUser AuthenticatedUser user, @PathVariable UUID lessonId,
            @RequestHeader("Idempotency-Key") UUID key, @Valid @RequestBody LessonController.Reason body) {
        return absences.report(user, key, lessonId, body.reason()).map(AbsenceReportView::of);
    }

    @GetMapping("/sites/{siteId}/absence-reports")
    public Mono<Page<AbsenceReportView>> bySite(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return absences.bySite(user, siteId, page, size).map(found -> found.map(AbsenceReportView::of));
    }
}
