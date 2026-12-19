package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.adapter.in.web.EnrollmentViews.AccountView;
import com.yowyob.DrissmanBackend.adapter.in.web.EnrollmentViews.ContractView;
import com.yowyob.DrissmanBackend.adapter.in.web.EnrollmentViews.EnrollmentView;
import com.yowyob.DrissmanBackend.adapter.in.web.EnrollmentViews.QuoteView;
import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.EnrollUseCase;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentStatus;
import com.yowyob.DrissmanBackend.domain.model.FileStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1")
public class EnrollmentController {

    private static final String KEY = "Idempotency-Key";

    private final EnrollUseCase enrollments;

    public EnrollmentController(EnrollUseCase enrollments) {
        this.enrollments = enrollments;
    }

    @PostMapping("/quotes")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<QuoteView> quote(@CurrentUser AuthenticatedUser user, @RequestHeader(KEY) UUID key,
            @Valid @RequestBody QuoteCreate body) {
        return enrollments.quote(user, key, body.offerId()).map(QuoteView::of);
    }

    @GetMapping("/quotes/{quoteId}")
    public Mono<QuoteView> quote(@CurrentUser AuthenticatedUser user, @PathVariable UUID quoteId) {
        return enrollments.quote(user, quoteId).map(QuoteView::of);
    }

    @PostMapping("/enrollments")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<EnrollmentView> open(@CurrentUser AuthenticatedUser user, @RequestHeader(KEY) UUID key,
            @Valid @RequestBody EnrollmentCreate body) {
        return enrollments.open(user, key, body.quoteId()).map(EnrollmentView::of);
    }

    @PostMapping("/enrollments/{enrollmentId}/submission")
    public Mono<EnrollmentView> submit(@CurrentUser AuthenticatedUser user, @PathVariable UUID enrollmentId,
            @RequestHeader(KEY) UUID key, @Valid @RequestBody EnrollmentSubmit body) {
        return enrollments.submit(user, key, enrollmentId, body.termsVersion()).map(EnrollmentView::of);
    }

    @GetMapping("/me/enrollments")
    public Mono<Page<EnrollmentView>> mine(@CurrentUser AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return enrollments.mine(user, page, size).map(found -> found.map(EnrollmentView::of));
    }

    @GetMapping("/enrollments/{enrollmentId}")
    public Mono<EnrollmentView> enrollment(@CurrentUser AuthenticatedUser user, @PathVariable UUID enrollmentId) {
        return enrollments.enrollment(user, enrollmentId).map(EnrollmentView::of);
    }

    @GetMapping("/sites/{siteId}/enrollments")
    public Mono<Page<EnrollmentView>> bySite(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @RequestParam(required = false) EnrollmentStatus status,
            @RequestParam(required = false) FileStatus fileStatus, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return enrollments.bySite(user, siteId, status, fileStatus, page, size)
                .map(found -> found.map(EnrollmentView::of));
    }

    @PutMapping("/enrollments/{enrollmentId}/instructor")
    public Mono<EnrollmentView> assign(@CurrentUser AuthenticatedUser user, @PathVariable UUID enrollmentId,
            @Valid @RequestBody InstructorAssignment body) {
        return enrollments.assignInstructor(user, enrollmentId, body.instructorId()).map(EnrollmentView::of);
    }

    @PostMapping("/enrollments/{enrollmentId}/termination")
    public Mono<EnrollmentView> terminate(@CurrentUser AuthenticatedUser user, @PathVariable UUID enrollmentId,
            @Valid @RequestBody LessonController.Reason body) {
        return enrollments.terminate(user, enrollmentId, body.reason()).map(EnrollmentView::of);
    }

    @GetMapping("/enrollments/{enrollmentId}/contract")
    public Mono<ContractView> contract(@CurrentUser AuthenticatedUser user, @PathVariable UUID enrollmentId) {
        return enrollments.contract(user, enrollmentId).map(ContractView::of);
    }

    @GetMapping("/enrollments/{enrollmentId}/account")
    public Mono<AccountView> account(@CurrentUser AuthenticatedUser user, @PathVariable UUID enrollmentId) {
        return enrollments.account(user, enrollmentId).map(AccountView::of);
    }

    record QuoteCreate(@NotNull UUID offerId) {
    }

    record EnrollmentCreate(@NotNull UUID quoteId) {
    }

    record EnrollmentSubmit(@NotNull @AssertTrue Boolean termsAccepted,
            @NotBlank @Size(max = 40) String termsVersion) {
    }

    record InstructorAssignment(@NotNull UUID instructorId) {
    }
}
