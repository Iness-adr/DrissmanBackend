package com.yowyob.DrissmanBackend.adapter.in.web;

import static com.yowyob.DrissmanBackend.adapter.in.web.ProblemWriter.problem;

import com.yowyob.DrissmanBackend.domain.model.DomainException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.reactive.result.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Erreurs au format RFC 9457 (application/problem+json), avec un {@code code} stable défini au contrat.
 *   - une erreur ATTENDUE est traduite avec le détail utile ;
 *   - une erreur INATTENDUE est journalisée côté serveur mais renvoyée sans détail interne.
 * La classe mère traduit les erreurs de Spring : route inconnue en 404, méthode refusée en 405, etc.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** Refus métier. */
    @ExceptionHandler
    public ResponseEntity<ProblemDetail> handleDomain(DomainException error) {
        HttpStatus status = switch (error.kind()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
            case STALE_VERSION -> HttpStatus.PRECONDITION_FAILED;
            case RULE -> HttpStatus.UNPROCESSABLE_ENTITY;
        };
        ProblemDetail problem = problem(status, error.code(), error.getMessage());
        if (!error.conflicts().isEmpty()) {
            problem.setProperty("conflicts", error.conflicts());
            problem.setProperty("alternatives", error.alternatives());
        }
        return ResponseEntity.status(status).body(problem);
    }

    /** Le statut reçu du Kernel est journalisé ; le client voit seulement ce qui le concerne. */
    @ExceptionHandler
    public ResponseEntity<ProblemDetail> handleKernel(KernelApiException error) {
        LOGGER.warn("Appel Kernel en échec ({}) : {}", error.status(), error.getMessage());
        return switch (error.status()) {
            case 403 -> respond(HttpStatus.FORBIDDEN, "KERNEL_ACCESS_DENIED", "Le Kernel refuse cette action.");
            case 504 -> respond(HttpStatus.GATEWAY_TIMEOUT, "KERNEL_TIMEOUT", "Le Kernel n'a pas répondu à temps.");
            default -> respond(HttpStatus.BAD_GATEWAY, "KERNEL_ERROR", "Le Kernel n'a pas pu traiter la demande.");
        };
    }

    @ExceptionHandler
    public ResponseEntity<ProblemDetail> handleTooLarge(DataBufferLimitException error) {
        return respond(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "Le contenu envoyé est trop volumineux.");
    }

    /** Filet de sécurité : journalisé en détail, renvoyé sans détail. */
    @ExceptionHandler
    public ResponseEntity<ProblemDetail> handleUnexpected(RuntimeException error) {
        LOGGER.error("Erreur inattendue", error);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Une erreur interne est survenue.");
    }

    private static ResponseEntity<ProblemDetail> respond(HttpStatus status, String code, String detail) {
        return ResponseEntity.status(status).body(problem(status, code, detail));
    }

    @Override
    protected Mono<ResponseEntity<Object>> handleWebExchangeBindException(WebExchangeBindException error,
            HttpHeaders headers, HttpStatusCode status, ServerWebExchange exchange) {
        return invalid(error, headers, status, exchange, error.getFieldErrors().stream()
                .map(e -> fieldError(e.getField(), e.getDefaultMessage())).toList());
    }

    @Override
    protected Mono<ResponseEntity<Object>> handleHandlerMethodValidationException(
            HandlerMethodValidationException error, HttpHeaders headers, HttpStatusCode status,
            ServerWebExchange exchange) {
        return invalid(error, headers, status, exchange, error.getParameterValidationResults().stream()
                .flatMap(r -> r.getResolvableErrors().stream()
                        .map(e -> fieldError(r.getMethodParameter().getParameterName(), e.getDefaultMessage())))
                .toList());
    }

    private Mono<ResponseEntity<Object>> invalid(Exception error, HttpHeaders headers, HttpStatusCode status,
            ServerWebExchange exchange, List<Map<String, String>> fields) {
        ProblemDetail problem = problem(HttpStatus.valueOf(status.value()), "VALIDATION_ERROR",
                "La requête est invalide.");
        problem.setProperty("errors", fields);
        return handleExceptionInternal(error, problem, headers, status, exchange);
    }

    private static Map<String, String> fieldError(String field, String message) {
        return Map.of("field", String.valueOf(field), "message", String.valueOf(message));
    }

    /** Ajoute le code stable aux erreurs produites par Spring. */
    @Override
    protected Mono<ResponseEntity<Object>> createResponseEntity(Object body, HttpHeaders headers,
            HttpStatusCode status, ServerWebExchange exchange) {
        if (body instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
            problem.setProperty("code", switch (status.value()) {
                case 400 -> "VALIDATION_ERROR";
                case 404 -> "NOT_FOUND";
                default -> HttpStatus.valueOf(status.value()).name();
            });
        }
        return super.createResponseEntity(body, headers, status, exchange);
    }
}
