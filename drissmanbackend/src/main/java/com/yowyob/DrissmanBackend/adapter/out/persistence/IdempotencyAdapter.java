package com.yowyob.DrissmanBackend.adapter.out.persistence;

import com.yowyob.DrissmanBackend.application.port.out.IdempotencyPort;
import java.util.UUID;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

@Repository
public class IdempotencyAdapter implements IdempotencyPort {

    private final DatabaseClient db;

    public IdempotencyAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Entry> lockAndFind(UUID userId, UUID key) {
        // Le verrou fait attendre un double-clic simultané jusqu'à la fin de la première demande.
        return db.sql("SELECT pg_advisory_xact_lock(hashtextextended(:k, 0))").bind("k", userId + ":" + key)
                .fetch().rowsUpdated()
                .then(Mono.defer(() -> db.sql("SELECT fingerprint, resource_id FROM idempotency_records"
                                + " WHERE user_id = :user AND key = :key").bind("user", userId).bind("key", key)
                        .map(row -> new Entry(row.get("fingerprint", String.class),
                                row.get("resource_id", UUID.class))).one()));
    }

    @Override
    public Mono<Void> save(UUID userId, UUID key, Entry entry) {
        return db.sql("INSERT INTO idempotency_records (user_id, key, fingerprint, resource_id)"
                        + " VALUES (:user, :key, :fingerprint, :resource)").bind("user", userId).bind("key", key)
                .bind("fingerprint", entry.fingerprint()).bind("resource", entry.resourceId())
                .fetch().rowsUpdated().then();
    }
}
