package com.yowyob.DrissmanBackend.adapter.out.persistence;

import com.yowyob.DrissmanBackend.application.port.out.EventOutboxPort;
import com.yowyob.DrissmanBackend.domain.event.DomainEvent;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

/** Ligne outbox écrite dans la transaction en cours (voir la migration 006). */
@Repository
public class EventOutboxAdapter implements EventOutboxPort {

    private final DatabaseClient db;
    private final JsonMapper json;

    public EventOutboxAdapter(DatabaseClient db, JsonMapper json) {
        this.db = db;
        this.json = json;
    }

    @Override
    public Mono<Void> append(DomainEvent e) {
        return db.sql("""
                INSERT INTO outbox_events (event_id, organization_id, context, event_type, schema_version,
                    aggregate_type, aggregate_id, payload, occurred_at)
                VALUES (:id, :org, :context, :type, :version, :aggregateType, :aggregate, CAST(:payload AS jsonb),
                    :at)""")
                .bind("id", e.eventId()).bind("org", e.organizationId()).bind("context", e.type().context().name())
                .bind("type", e.type().name()).bind("version", DomainEvent.SCHEMA_VERSION)
                .bind("aggregateType", e.type().aggregateType()).bind("aggregate", e.aggregateId())
                .bind("payload", json.writeValueAsString(e.data())).bind("at", e.occurredAt())
                .fetch().rowsUpdated().then();
    }
}
