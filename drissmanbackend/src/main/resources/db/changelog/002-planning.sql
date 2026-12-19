--liquibase formatted sql

-- Planning des séances pratiques. Ce que le Kernel gère déjà n'est PAS recopié : comptes,
-- personnel et sites n'ont pas de table ici, seulement leur identifiant Kernel.
--   organization_id = organizationId Kernel ; site_id = agencyId Kernel.

--changeset drissman:002-extension
-- Nécessaire aux contraintes d'exclusion mêlant uuid (=) et intervalle (&&).
CREATE EXTENSION IF NOT EXISTS btree_gist;

--changeset drissman:002-enrollments
CREATE TABLE enrollments (
    id                   uuid PRIMARY KEY,
    organization_id      uuid         NOT NULL,
    site_id              uuid         NOT NULL,
    -- Version d'offre souscrite : une version publiée ne change plus, elle tient lieu de contrat (RM-004).
    offer_version_id     uuid         NOT NULL,
    quote_id             uuid         UNIQUE,
    student_id           uuid         NOT NULL,
    student_name         varchar(200) NOT NULL,
    licence_category     varchar(8)   NOT NULL,
    status               varchar(16)  NOT NULL
        CHECK (status IN ('DRAFT', 'SUBMITTED', 'ACTIVE', 'TERMINATED', 'COMPLETED')),
    -- Dossier d'examen : sans effet sur l'accès aux cours.
    file_status          varchar(16)  NOT NULL DEFAULT 'PENDING'
        CHECK (file_status IN ('PENDING', 'UNDER_REVIEW', 'INCOMPLETE', 'COMPLETE')),
    file_decision_reason varchar(1000),
    instructor_id        uuid,
    instructor_name      varchar(200),
    -- Place réservée dans l'offre dès le début du paiement, rendue si le paiement échoue.
    seat_held            boolean      NOT NULL DEFAULT false,
    terms_version        varchar(40),
    created_at           timestamptz  NOT NULL DEFAULT now(),
    submitted_at         timestamptz,
    activated_at         timestamptz
);
CREATE INDEX idx_enrollments_site ON enrollments (organization_id, site_id, status);
CREATE INDEX idx_enrollments_student ON enrollments (student_id, created_at);
-- RM-ELV-001 : une seule inscription active par catégorie, sur toute la plateforme. Le contrôle porte
-- aussi sur une inscription en cours de paiement : personne ne paie une place qu'il ne pourra pas avoir.
CREATE UNIQUE INDEX uq_enrollments_active ON enrollments (student_id, licence_category)
    WHERE status = 'ACTIVE' OR seat_held;

--changeset drissman:002-vehicles
-- L'identité du véhicule est la ressource Kernel (même id). DRISSMAN ajoute la compatibilité permis.
CREATE TABLE vehicles (
    id                 uuid PRIMARY KEY,
    organization_id    uuid         NOT NULL,
    site_id            uuid         NOT NULL,
    registration       varchar(32)  NOT NULL,
    brand              varchar(80),
    model              varchar(80),
    licence_categories varchar(8)[] NOT NULL CHECK (cardinality(licence_categories) > 0),
    version            integer      NOT NULL DEFAULT 1,
    CONSTRAINT uq_vehicles_registration UNIQUE (organization_id, registration)
);
CREATE INDEX idx_vehicles_site ON vehicles (organization_id, site_id);

--changeset drissman:002-instructors
CREATE TABLE instructor_licences (
    organization_id  uuid       NOT NULL,
    instructor_id    uuid       NOT NULL,
    licence_category varchar(8) NOT NULL,
    PRIMARY KEY (organization_id, instructor_id, licence_category)
);
CREATE TABLE instructor_availability (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid        NOT NULL,
    site_id         uuid        NOT NULL,
    instructor_id   uuid        NOT NULL,
    day_of_week     varchar(9)  NOT NULL,
    starts_at       time        NOT NULL,
    ends_at         time        NOT NULL,
    CHECK (starts_at < ends_at)
);
CREATE INDEX idx_availability ON instructor_availability (organization_id, instructor_id, site_id);

--changeset drissman:002-unavailabilities
CREATE TABLE unavailabilities (
    id              uuid PRIMARY KEY,
    organization_id uuid         NOT NULL,
    resource_type   varchar(10)  NOT NULL CHECK (resource_type IN ('INSTRUCTOR', 'VEHICLE')),
    resource_id     uuid         NOT NULL,
    starts_at       timestamptz  NOT NULL,
    ends_at         timestamptz  NOT NULL,
    reason          varchar(1000) NOT NULL,
    cancelled_at    timestamptz,
    CHECK (starts_at < ends_at)
);
CREATE INDEX idx_unavailabilities ON unavailabilities (resource_id, starts_at) WHERE cancelled_at IS NULL;

--changeset drissman:002-lessons
CREATE TABLE lessons (
    id              uuid PRIMARY KEY,
    organization_id uuid         NOT NULL,
    site_id         uuid         NOT NULL,
    enrollment_id   uuid         NOT NULL REFERENCES enrollments (id),
    student_id      uuid         NOT NULL,
    student_name    varchar(200) NOT NULL,
    instructor_id   uuid         NOT NULL,
    instructor_name varchar(200) NOT NULL,
    vehicle_id      uuid         NOT NULL REFERENCES vehicles (id),
    vehicle_registration varchar(32) NOT NULL,
    starts_at       timestamptz  NOT NULL,
    ends_at         timestamptz  NOT NULL,
    meeting_point   varchar(300) NOT NULL,
    status          varchar(12)  NOT NULL
        CHECK (status IN ('PLANNED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED', 'ABSENT')),
    started_at      timestamptz,
    completed_at    timestamptz,
    version         integer      NOT NULL DEFAULT 1,
    CHECK (starts_at < ends_at),
    -- RM-007 : dernier rempart contre la double réservation, même entre deux auto-écoles et même si
    -- deux gérants valident à la même milliseconde. '[)' : deux séances peuvent se suivre.
    CONSTRAINT ex_lessons_student EXCLUDE USING gist
        (student_id WITH =, tstzrange(starts_at, ends_at, '[)') WITH &&)
        WHERE (status IN ('PLANNED', 'IN_PROGRESS', 'COMPLETED')),
    CONSTRAINT ex_lessons_instructor EXCLUDE USING gist
        (instructor_id WITH =, tstzrange(starts_at, ends_at, '[)') WITH &&)
        WHERE (status IN ('PLANNED', 'IN_PROGRESS', 'COMPLETED')),
    CONSTRAINT ex_lessons_vehicle EXCLUDE USING gist
        (vehicle_id WITH =, tstzrange(starts_at, ends_at, '[)') WITH &&)
        WHERE (status IN ('PLANNED', 'IN_PROGRESS', 'COMPLETED'))
);
CREATE INDEX idx_lessons_site ON lessons (organization_id, site_id, starts_at);
CREATE INDEX idx_lessons_enrollment ON lessons (enrollment_id);

--changeset drissman:002-quota
-- RM-006 : le solde est toujours recalculé depuis ces écritures ; aucun compteur modifiable.
CREATE TABLE quota_movements (
    id              uuid PRIMARY KEY,
    organization_id uuid        NOT NULL,
    enrollment_id   uuid        NOT NULL REFERENCES enrollments (id),
    student_id      uuid        NOT NULL,
    training        varchar(8)  NOT NULL CHECK (training IN ('THEORY', 'PRACTICE')),
    type            varchar(12) NOT NULL CHECK (type IN ('CREDIT', 'DEBIT')),
    minutes         integer     NOT NULL CHECK (minutes > 0),
    lesson_id       uuid REFERENCES lessons (id),
    created_at      timestamptz NOT NULL,
    CHECK (type = 'CREDIT' OR lesson_id IS NOT NULL)
);
CREATE INDEX idx_quota_enrollment ON quota_movements (enrollment_id, created_at);
-- EF-MON-004 : pas de double débit pour une même séance, même en cas de rejeu.
CREATE UNIQUE INDEX uq_quota_lesson_type ON quota_movements (lesson_id, type) WHERE lesson_id IS NOT NULL;

--changeset drissman:002-absences
CREATE TABLE absence_reports (
    id               uuid PRIMARY KEY,
    organization_id  uuid          NOT NULL,
    site_id          uuid          NOT NULL,
    lesson_id        uuid          NOT NULL REFERENCES lessons (id),
    -- Créneau visé : un signalement ne suit pas la séance si le gérant la déplace.
    lesson_starts_at timestamptz   NOT NULL,
    student_id       uuid          NOT NULL,
    reported_by      uuid          NOT NULL,
    reason           varchar(1000) NOT NULL,
    reported_at      timestamptz   NOT NULL,
    CONSTRAINT uq_absences_reporter UNIQUE (lesson_id, lesson_starts_at, reported_by)
);
CREATE INDEX idx_absences_site ON absence_reports (organization_id, site_id, reported_at);

--changeset drissman:002-idempotency
CREATE TABLE idempotency_records (
    user_id      uuid        NOT NULL,
    key          uuid        NOT NULL,
    fingerprint  varchar(64) NOT NULL,
    resource_id  uuid        NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, key)
);

--changeset drissman:002-audit
CREATE TABLE audit_events (
    id              uuid PRIMARY KEY,
    organization_id uuid,
    actor_id        uuid          NOT NULL,
    actor_role      varchar(80)   NOT NULL,
    action          varchar(60)   NOT NULL,
    resource_type   varchar(40)   NOT NULL,
    resource_id     uuid          NOT NULL,
    reason          varchar(1000),
    before_state    jsonb,
    after_state     jsonb,
    occurred_at     timestamptz   NOT NULL
);
CREATE INDEX idx_audit ON audit_events (organization_id, occurred_at);

--changeset drissman:002-audit-immutable splitStatements:false
-- RM-002 : journal inaltérable, y compris pour l'application elle-même.
CREATE FUNCTION reject_audit_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_events est en ajout seul';
END $$;
CREATE TRIGGER trg_audit_immutable BEFORE UPDATE OR DELETE OR TRUNCATE ON audit_events
    FOR EACH STATEMENT EXECUTE FUNCTION reject_audit_change();

--changeset drissman:002-row-level-security splitStatements:false
-- RM-001 : second rempart. Sans contexte posé par l'application, aucune ligne n'est visible.
-- FORCE : s'applique aussi au propriétaire des tables. Un SUPERUTILISATEUR y échappe toujours :
-- l'application ne doit donc jamais se connecter avec un tel compte.
CREATE FUNCTION current_org() RETURNS uuid LANGUAGE sql STABLE AS
    $$ SELECT nullif(current_setting('app.current_tenant', true), '')::uuid $$;
CREATE FUNCTION current_app_user() RETURNS uuid LANGUAGE sql STABLE AS
    $$ SELECT nullif(current_setting('app.current_user', true), '')::uuid $$;
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['enrollments', 'vehicles', 'instructor_licences', 'instructor_availability',
        'unavailabilities', 'lessons', 'quota_movements', 'absence_reports', 'audit_events'] LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY tenant_isolation ON %I USING (organization_id = current_org())', t);
    END LOOP;
    -- L'élève peut suivre des formations dans plusieurs auto-écoles : il voit ses propres lignes.
    FOREACH t IN ARRAY ARRAY['enrollments', 'lessons', 'quota_movements', 'absence_reports'] LOOP
        EXECUTE format('CREATE POLICY own_data ON %I USING (student_id = current_app_user())', t);
    END LOOP;
    CREATE POLICY own_actions ON audit_events FOR INSERT WITH CHECK (actor_id = current_app_user());
END $$;
