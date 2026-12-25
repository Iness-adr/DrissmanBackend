--liquibase formatted sql

-- Outbox des événements métier (§5 et §6 du document de répartition).
-- Chaque ligne est écrite dans la même transaction que la donnée qu'elle décrit. event_id est stable : c'est la
-- clé de déduplication des consommateurs (livraison au moins une fois).
--
-- Reste au socle (Personne 4) : le relais vers Kafka, qui lit les lignes non publiées dans l'ordre de seq,
-- les publie puis renseigne published_at ; la table de déduplication des consommateurs.

--changeset drissman:006-outbox
CREATE TABLE outbox_events (
    seq             bigserial     UNIQUE,
    event_id        uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    context         varchar(30)   NOT NULL,
    event_type      varchar(60)   NOT NULL,
    schema_version  integer       NOT NULL,
    aggregate_type  varchar(40)   NOT NULL,
    aggregate_id    uuid          NOT NULL,
    payload         jsonb         NOT NULL,
    occurred_at     timestamptz   NOT NULL,
    published_at    timestamptz
);
CREATE INDEX idx_outbox_unpublished ON outbox_events (seq) WHERE published_at IS NULL;
CREATE INDEX idx_outbox_aggregate ON outbox_events (aggregate_id, seq);

--changeset drissman:006-outbox-security splitStatements:false
-- L'application ne fait qu'ajouter des lignes, et seulement pour le tenant de la transaction (INV-SEC-01).
-- Aucune politique de lecture : le relais lira avec un rôle dédié, à définir par le socle (BYPASSRLS ou fonction
-- SECURITY DEFINER), sans ouvrir ces données au rôle de l'application.
ALTER TABLE outbox_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE outbox_events FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_append ON outbox_events FOR INSERT WITH CHECK (organization_id = current_org());
-- Un événement émis ne change plus, sauf sa date de publication renseignée par le relais.
CREATE FUNCTION reject_outbox_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.event_id <> OLD.event_id OR NEW.organization_id <> OLD.organization_id OR NEW.event_type <> OLD.event_type
            OR NEW.payload <> OLD.payload OR NEW.occurred_at <> OLD.occurred_at
            OR OLD.published_at IS NOT NULL THEN
        RAISE EXCEPTION 'un événement émis ne peut plus être modifié';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_outbox_immutable BEFORE UPDATE ON outbox_events FOR EACH ROW
    EXECUTE FUNCTION reject_outbox_change();
