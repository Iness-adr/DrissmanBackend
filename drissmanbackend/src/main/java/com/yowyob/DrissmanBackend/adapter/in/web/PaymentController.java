package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.adapter.in.web.EnrollmentViews.PaymentView;
import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.PayUseCase;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.Payment;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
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
public class PaymentController {

    private final PayUseCase payments;

    public PaymentController(PayUseCase payments) {
        this.payments = payments;
    }

    @PostMapping("/enrollments/{enrollmentId}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<PaymentView> pay(@CurrentUser AuthenticatedUser user, @PathVariable UUID enrollmentId,
            @RequestHeader("Idempotency-Key") UUID key, @Valid @RequestBody PaymentCreate body) {
        return payments.pay(user, key, enrollmentId, body.installmentId(), body.method(), body.phone())
                .map(PaymentView::of);
    }

    @GetMapping("/enrollments/{enrollmentId}/payments")
    public Mono<Page<PaymentView>> byEnrollment(@CurrentUser AuthenticatedUser user, @PathVariable UUID enrollmentId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return payments.payments(user, enrollmentId, page, size).map(found -> found.map(PaymentView::of));
    }

    @GetMapping("/sites/{siteId}/payments")
    public Mono<Page<PaymentView>> bySite(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @RequestParam(required = false) Payment.Status status, @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return payments.sitePayments(user, siteId, status, from, to, page, size)
                .map(found -> found.map(PaymentView::of));
    }

    @GetMapping("/payments/{paymentId}")
    public Mono<PaymentView> payment(@CurrentUser AuthenticatedUser user, @PathVariable UUID paymentId) {
        return payments.payment(user, paymentId).map(PaymentView::of);
    }

    /** Appelé par le Kernel, sans jeton. Toujours 202 : la réponse ne dit pas si l'ordre existe. */
    @PostMapping("/integrations/payment-notifications")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Mono<Void> notified(@Valid @RequestBody PaymentNotification body) {
        return payments.notified(body.orderId());
    }

    /** Numéro mobile camerounais : neuf chiffres commençant par 6, indicatif facultatif. */
    record PaymentCreate(@NotNull UUID installmentId, @NotNull Payment.Method method,
            @Pattern(regexp = "(\\+?237)?6\\d{8}") String phone) {
    }

    record PaymentNotification(@NotBlank @Size(max = 100) String orderId) {
    }
}
