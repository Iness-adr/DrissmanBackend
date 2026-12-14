package com.yowyob.DrissmanBackend.adapter.in.web;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ServerWebInputException;
import reactor.core.publisher.Mono;

/**
 * Réponses d'erreur normalisées pour toute l'API.
 *
 * Sans ce gestionnaire, une erreur de validation ou une exception inattendue remonte au client sous
 * une forme brute (trace, message interne). Deux règles :
 *   - une erreur ATTENDUE (validation, argument invalide) est traduite en 400 avec le détail utile ;
 *   - une erreur INATTENDUE est journalisée côté serveur mais renvoyée sans détail interne, pour ne
 *     pas exposer la structure de l'application.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** Corps d'erreur commun : même forme quel que soit le cas, pour des clients prévisibles. */
    private static Map<String, Object> body(HttpStatus status, String message, Map<String, String> details) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", false);
        payload.put("status", status.value());
        payload.put("error", status.getReasonPhrase());
        payload.put("message", message);
        if (details != null && !details.isEmpty()) {
            payload.put("details", details);
        }
        payload.put("timestamp", Instant.now().toString());
        return payload;
    }

    /** Validation d'un @RequestBody : on renvoie les champs fautifs, pas une trace. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Mono<ResponseEntity<Map<String, Object>>> handleValidation(MethodArgumentNotValidException exception) {
        Map<String, String> fields = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors()
                .forEach(error -> fields.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return Mono.just(ResponseEntity.badRequest()
                .body(body(HttpStatus.BAD_REQUEST, "La requête est invalide.", fields)));
    }

    /** Corps illisible, en-tête manquant ou type de paramètre incorrect. */
    @ExceptionHandler(ServerWebInputException.class)
    public Mono<ResponseEntity<Map<String, Object>>> handleInput(ServerWebInputException exception) {
        return Mono.just(ResponseEntity.badRequest()
                .body(body(HttpStatus.BAD_REQUEST, exception.getReason() == null
                        ? "Requête invalide." : exception.getReason(), null)));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public Mono<ResponseEntity<Map<String, Object>>> handleIllegalArgument(IllegalArgumentException exception) {
        return Mono.just(ResponseEntity.badRequest()
                .body(body(HttpStatus.BAD_REQUEST, exception.getMessage(), null)));
    }

    /** Erreur d'appel au Kernel : le statut d'origine est conservé pour rester diagnosticable. */
    @ExceptionHandler(KernelApiException.class)
    public Mono<ResponseEntity<Map<String, Object>>> handleKernel(KernelApiException exception) {
        HttpStatus status = HttpStatus.resolve(exception.status()) == null
                ? HttpStatus.BAD_GATEWAY
                : HttpStatus.valueOf(exception.status());
        LOGGER.warn("Appel Kernel en échec ({}) : {}", exception.status(), exception.getMessage());
        return Mono.just(ResponseEntity.status(status)
                .body(body(status, "Le service Kernel a refusé la requête.", null)));
    }

    /** Filet de sécurité : journalisé en détail, renvoyé sans détail. */
    @ExceptionHandler(Exception.class)
    public Mono<ResponseEntity<Map<String, Object>>> handleUnexpected(Exception exception) {
        LOGGER.error("Erreur inattendue", exception);
        return Mono.just(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(body(HttpStatus.INTERNAL_SERVER_ERROR, "Une erreur interne est survenue.", null)));
    }
}
