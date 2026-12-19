package com.yowyob.DrissmanBackend.application.port.out;

import java.util.UUID;
import reactor.core.publisher.Mono;

public interface IdempotencyPort {
    /** Verrouille la clé puis rend l'enregistrement existant, s'il y en a un. */
    Mono<Entry> lockAndFind(UUID userId, UUID key);

    Mono<Void> save(UUID userId, UUID key, Entry entry);

    record Entry(String fingerprint, UUID resourceId) {
    }
}
