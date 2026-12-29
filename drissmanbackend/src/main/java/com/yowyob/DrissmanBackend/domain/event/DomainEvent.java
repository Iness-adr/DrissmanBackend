package com.yowyob.DrissmanBackend.domain.event;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Événement métier publié par un contexte borné (§6 du document de répartition, contextes du glossaire).
 *
 * <p>Il est écrit dans la table outbox dans la même transaction que la donnée qu'il décrit : s'il existe, l'action
 * a eu lieu, et inversement. Le relais vers Kafka et les consommateurs idempotents relèvent du socle (Personne 4).
 * {@code eventId} est fixé à la création et ne change plus : c'est la clé de déduplication des consommateurs.
 *
 * <p>Les données restent minimales : identifiants et valeurs utiles aux autres contextes, aucune donnée
 * personnelle au-delà des identifiants.
 *
 * @param organizationId tenant de l'événement, toujours présent (INV-SEC-01)
 * @param data           contenu propre au type, sérialisé en JSON
 */
public record DomainEvent(UUID eventId, Type type, UUID organizationId, UUID aggregateId, Map<String, Object> data,
        Instant occurredAt) {

    /** Version du format des données, à incrémenter si un type change de forme. */
    public static final int SCHEMA_VERSION = 1;

    public DomainEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(organizationId, "organizationId");
        Objects.requireNonNull(aggregateId, "aggregateId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        data = Map.copyOf(data);
    }

    public static DomainEvent of(Type type, UUID organizationId, UUID aggregateId, Map<String, Object> data,
            Instant occurredAt) {
        return new DomainEvent(UUID.randomUUID(), type, organizationId, aggregateId, data, occurredAt);
    }

    /**
     * Types émis, avec leur contexte propriétaire. Les noms reprennent ceux du glossaire, sans accents pour rester
     * utilisables comme noms de sujets Kafka.
     */
    public enum Type {
        // Contexte 3, Catalogue et Offres (Personne 1)
        OffrePubliee(Context.CATALOGUE, "OFFER"),
        VersionOffreCreee(Context.CATALOGUE, "OFFER"),
        OffreDesactivee(Context.CATALOGUE, "OFFER"),
        // Contexte 4, Inscription et Dossier (Personne 1)
        ContratSigne(Context.INSCRIPTION, "ENROLLMENT"),
        PieceRejetee(Context.INSCRIPTION, "ENROLLMENT_DOCUMENT"),
        DossierComplet(Context.INSCRIPTION, "ENROLLMENT"),
        InscriptionValidee(Context.INSCRIPTION, "ENROLLMENT"),
        // Contexte 5, Facturation et Paiements (Personne 3)
        PaiementConfirme(Context.FACTURATION, "PAYMENT"),
        CreanceSoldee(Context.FACTURATION, "ENROLLMENT");

        private final Context context;
        private final String aggregateType;

        Type(Context context, String aggregateType) {
            this.context = context;
            this.aggregateType = aggregateType;
        }

        public Context context() {
            return context;
        }

        public String aggregateType() {
            return aggregateType;
        }
    }

    /** Contextes bornés du glossaire. */
    public enum Context { CATALOGUE, INSCRIPTION, FACTURATION }
}
