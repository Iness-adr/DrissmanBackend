package com.yowyob.DrissmanBackend.application.service;

import com.yowyob.DrissmanBackend.application.port.out.IdempotencyPort;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** Rejouer une demande identique rend la même ressource sans refaire l'action. À appeler en transaction. */
@Component
public class IdempotencyGuard {

    private final IdempotencyPort records;

    public IdempotencyGuard(IdempotencyPort records) {
        this.records = records;
    }

    public <T> Mono<T> once(UUID userId, UUID key, Object request, Function<UUID, Mono<T>> reload,
            Function<T, UUID> idOf, Supplier<Mono<T>> action) {
        String fingerprint = hash(request.toString());
        return records.lockAndFind(userId, key)
                .map(entry -> {
                    if (!entry.fingerprint().equals(fingerprint)) {
                        return Mono.<T>error(DomainException.conflict("IDEMPOTENCY_KEY_REUSED",
                                "Cette clé a déjà servi pour une autre demande."));
                    }
                    return reload.apply(entry.resourceId());
                })
                .defaultIfEmpty(Mono.defer(action).flatMap(result -> records
                        .save(userId, key, new IdempotencyPort.Entry(fingerprint, idOf.apply(result)))
                        .thenReturn(result)))
                .flatMap(Function.identity());
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
