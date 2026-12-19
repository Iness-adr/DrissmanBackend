package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.adapter.in.web.EnrollmentViews.EvaluationView;
import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.EvaluateLessonsUseCase;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.Evaluation.Marks;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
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
public class EvaluationController {

    private final EvaluateLessonsUseCase evaluations;

    public EvaluationController(EvaluateLessonsUseCase evaluations) {
        this.evaluations = evaluations;
    }

    @PostMapping("/lessons/{lessonId}/evaluation")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<EvaluationView> evaluate(@CurrentUser AuthenticatedUser user, @PathVariable UUID lessonId,
            @RequestHeader("Idempotency-Key") UUID key, @Valid @RequestBody EvaluationInput body) {
        return evaluations.evaluate(user, key, lessonId, new Marks(body.vehicleKnowledge(), body.traffic(),
                body.parking()), body.observations()).map(EvaluationView::of);
    }

    @PostMapping("/evaluations/{evaluationId}/corrections")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<EvaluationView> correct(@CurrentUser AuthenticatedUser user, @PathVariable UUID evaluationId,
            @Valid @RequestBody EvaluationCorrection body) {
        return evaluations.correct(user, evaluationId, new Marks(body.vehicleKnowledge(), body.traffic(),
                body.parking()), body.observations(), body.reason()).map(EvaluationView::of);
    }

    @GetMapping("/enrollments/{enrollmentId}/evaluations")
    public Mono<Page<EvaluationView>> evaluations(@CurrentUser AuthenticatedUser user, @PathVariable UUID enrollmentId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return evaluations.evaluations(user, enrollmentId, page, size).map(found -> found.map(EvaluationView::of));
    }

    record EvaluationInput(@NotNull @Min(0) @Max(5) BigDecimal vehicleKnowledge,
            @NotNull @Min(0) @Max(8) BigDecimal traffic, @NotNull @Min(0) @Max(7) BigDecimal parking,
            @Size(max = 2000) String observations) {
    }

    record EvaluationCorrection(@NotNull @Min(0) @Max(5) BigDecimal vehicleKnowledge,
            @NotNull @Min(0) @Max(8) BigDecimal traffic, @NotNull @Min(0) @Max(7) BigDecimal parking,
            @Size(max = 2000) String observations, @NotBlank @Size(min = 3, max = 1000) String reason) {
    }
}
