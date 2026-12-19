package com.yowyob.DrissmanBackend.application.security;

import com.yowyob.DrissmanBackend.application.port.out.SchoolRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** Reconnaît le propriétaire d'une auto-école, à partir de ce que DRISSMAN a enregistré à sa création. */
@Component
public class OwnerContext {

    private final TransactionPort transaction;
    private final SchoolRepositoryPort schools;

    public OwnerContext(TransactionPort transaction, SchoolRepositoryPort schools) {
        this.transaction = transaction;
        this.schools = schools;
    }

    /**
     * @param requested auto-école demandée par un propriétaire qui en a plusieurs. Elle ne compte que s'il la
     *                  possède vraiment : pour tout autre utilisateur, la demande est ignorée.
     */
    public Mono<AuthenticatedUser> resolve(AuthenticatedUser user, UUID requested) {
        return transaction.execute(user, () -> schools.ownedBy(user.userId())).map(owned -> {
            UUID organization = choose(user, requested, owned);
            return !owned.contains(organization) ? user : new AuthenticatedUser(user.userId(), organization, null,
                    user.permissions(), true, user.accessToken());
        });
    }

    private static UUID choose(AuthenticatedUser user, UUID requested, List<UUID> owned) {
        if (requested != null && owned.contains(requested)) return requested;
        if (user.organizationId() != null) return user.organizationId();
        // Juste après la création, le jeton n'a pas encore de contexte : une seule auto-école, aucun doute.
        return owned.size() == 1 ? owned.getFirst() : null;
    }
}
