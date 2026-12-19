package com.yowyob.DrissmanBackend.adapter.out.persistence;

import static com.yowyob.DrissmanBackend.adapter.out.persistence.Sql.bindNullable;

import com.yowyob.DrissmanBackend.application.port.out.AuditPort;
import java.time.Clock;
import java.util.UUID;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class AuditAdapter implements AuditPort {

    private final DatabaseClient db;
    private final JsonMapper json;
    private final Clock clock;

    public AuditAdapter(DatabaseClient db, JsonMapper json, Clock clock) {
        this.db = db;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public Mono<Void> record(Entry e) {
        var spec = db.sql("""
                INSERT INTO audit_events (id, organization_id, actor_id, actor_role, action, resource_type, resource_id,
                    reason, before_state, after_state, occurred_at)
                VALUES (:id, :org, :actor, :role, :action, :type, :resource, :reason, CAST(:before AS jsonb),
                    CAST(:after AS jsonb), :at)""")
                .bind("id", UUID.randomUUID()).bind("actor", e.actor().userId()).bind("role",
                        // Le propriétaire fait lui-même le travail du gérant : le journal doit le dire.
                        e.actor().owner() && "GERANT".equals(e.actorRole()) ? "SUPER_GERANT" : e.actorRole())
                .bind("action", e.action()).bind("type", e.resourceType()).bind("resource", e.resourceId())
                .bind("at", clock.instant());
        spec = bindNullable(spec, "org", e.organizationId(), UUID.class);
        spec = bindNullable(spec, "reason", e.reason(), String.class);
        spec = bindNullable(spec, "before", toJson(e.before()), String.class);
        spec = bindNullable(spec, "after", toJson(e.after()), String.class);
        return spec.fetch().rowsUpdated().then();
    }

    private String toJson(Object value) {
        return value == null ? null : json.writeValueAsString(value);
    }
}
