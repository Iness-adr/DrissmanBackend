package com.yowyob.DrissmanBackend.adapter.out.persistence;

import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.application.security.Permission;
import java.util.function.Supplier;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

/**
 * Pose l'organisation et l'utilisateur lus par les politiques RLS. Le troisième argument ({@code true})
 * limite ces valeurs à la transaction : une connexion rendue au pool n'en garde aucune trace.
 */
@Component
public class TransactionAdapter implements TransactionPort {

    private final DatabaseClient db;
    private final TransactionalOperator operator;

    public TransactionAdapter(DatabaseClient db, TransactionalOperator operator) {
        this.db = db;
        this.operator = operator;
    }

    @Override
    public <T> Mono<T> execute(AuthenticatedUser user, Supplier<Mono<T>> work) {
        return db.sql("""
                SELECT set_config('app.current_tenant', :org, true), set_config('app.current_user', :usr, true),
                    set_config('app.platform_admin', :platform, true)""")
                .bind("org", user.organizationId() == null ? "" : user.organizationId().toString())
                .bind("usr", user.userId().toString())
                .bind("platform", String.valueOf(user.has(Permission.PLATFORM_MANAGE)))
                .fetch().one().then(Mono.defer(work)).as(operator::transactional);
    }
}
