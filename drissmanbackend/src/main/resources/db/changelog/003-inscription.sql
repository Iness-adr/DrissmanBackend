--liquibase formatted sql

-- Auto-écoles, offres, paiements, pièces et évaluations.
-- Le Kernel reste la référence des organisations, agences, comptes, fichiers et ordres de paiement :
-- les identifiants ci-dessous sont les siens. DRISSMAN garde ce que le Kernel ne publie pas sans jeton
-- (vitrine) ou ne connaît pas (agrément, offres, pièces, évaluations).

--changeset drissman:003-schools
CREATE TABLE auto_schools (
    id              uuid PRIMARY KEY,
    owner_id        uuid          NOT NULL,
    legal_name      varchar(200)  NOT NULL,
    trade_name      varchar(200),
    approval_number varchar(80)   NOT NULL,
    address         jsonb         NOT NULL,
    phone           varchar(30)   NOT NULL,
    email           varchar(200)  NOT NULL,
    status          varchar(12)   NOT NULL
        CHECK (status IN ('PENDING', 'ACTIVE', 'REJECTED', 'SUSPENDED', 'DEACTIVATED')),
    created_at      timestamptz   NOT NULL
);
CREATE INDEX idx_auto_schools_owner ON auto_schools (owner_id);
CREATE TABLE sites (
    id                 uuid PRIMARY KEY,
    organization_id    uuid          NOT NULL REFERENCES auto_schools (id),
    kernel_code        varchar(40)   NOT NULL,
    name               varchar(200)  NOT NULL,
    address            jsonb         NOT NULL,
    city               varchar(100)  NOT NULL,
    district           varchar(100),
    latitude           double precision CHECK (latitude BETWEEN -90 AND 90),
    longitude          double precision CHECK (longitude BETWEEN -180 AND 180),
    phone              varchar(30)   NOT NULL,
    email              varchar(200),
    opening_hours      jsonb         NOT NULL,
    licence_categories varchar(8)[]  NOT NULL CHECK (cardinality(licence_categories) > 0),
    status             varchar(8)    NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE')),
    version            integer       NOT NULL DEFAULT 1
);
CREATE INDEX idx_sites_organization ON sites (organization_id);

--changeset drissman:003-offers
-- Une ligne par version. Les conditions d'une version publiée ne sont plus jamais modifiées (RM-003).
CREATE TABLE offers (
    version_id       uuid PRIMARY KEY,
    offer_id         uuid         NOT NULL,
    organization_id  uuid         NOT NULL,
    site_id          uuid         NOT NULL REFERENCES sites (id),
    version_number   integer      NOT NULL,
    status           varchar(10)  NOT NULL CHECK (status IN ('DRAFT', 'PUBLISHED', 'EXPIRED', 'WITHDRAWN')),
    licence_category varchar(8)   NOT NULL,
    terms            jsonb        NOT NULL,
    valid_until      timestamptz  NOT NULL,
    capacity         integer CHECK (capacity > 0),
    seats_taken      integer      NOT NULL DEFAULT 0 CHECK (seats_taken >= 0),
    published_at     timestamptz,
    created_at       timestamptz  NOT NULL,
    version          integer      NOT NULL DEFAULT 1,
    CONSTRAINT uq_offers_version UNIQUE (offer_id, version_number),
    -- Dernier rempart : jamais plus d'inscrits que de places.
    CONSTRAINT ck_offers_capacity CHECK (capacity IS NULL OR seats_taken <= capacity)
);
CREATE INDEX idx_offers_site ON offers (site_id, status);
CREATE UNIQUE INDEX uq_offers_published ON offers (offer_id) WHERE status = 'PUBLISHED';
ALTER TABLE enrollments ADD CONSTRAINT fk_enrollments_offer FOREIGN KEY (offer_version_id)
    REFERENCES offers (version_id);
CREATE TABLE quotes (
    id               uuid PRIMARY KEY,
    student_id       uuid        NOT NULL,
    offer_version_id uuid        NOT NULL REFERENCES offers (version_id),
    created_at       timestamptz NOT NULL
);
ALTER TABLE enrollments ADD CONSTRAINT fk_enrollments_quote FOREIGN KEY (quote_id) REFERENCES quotes (id);

--changeset drissman:003-offers-immutable splitStatements:false
CREATE FUNCTION reject_offer_terms_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status <> 'DRAFT' AND (NEW.terms <> OLD.terms OR NEW.valid_until <> OLD.valid_until
            OR NEW.capacity IS DISTINCT FROM OLD.capacity OR NEW.licence_category <> OLD.licence_category) THEN
        RAISE EXCEPTION 'une offre publiée ne peut plus être modifiée';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_offer_terms BEFORE UPDATE ON offers FOR EACH ROW EXECUTE FUNCTION reject_offer_terms_change();

--changeset drissman:003-documents
-- Pièces du dossier d'examen. Liste de départ : les exemples du CDC, à confirmer avec la réglementation.
CREATE TABLE document_requirements (
    licence_category varchar(8)    NOT NULL,
    version_number   integer       NOT NULL,
    documents        varchar(32)[] NOT NULL,
    effective_from   timestamptz   NOT NULL,
    PRIMARY KEY (licence_category, version_number)
);
INSERT INTO document_requirements
    SELECT c, 1, ARRAY['IDENTITY_DOCUMENT', 'MEDICAL_CERTIFICATE', 'PHOTO'], '2026-01-01T00:00:00Z'
    FROM unnest(ARRAY['A', 'B', 'C', 'D']) AS c;
CREATE TABLE enrollment_documents (
    id               uuid PRIMARY KEY,
    organization_id  uuid          NOT NULL,
    site_id          uuid          NOT NULL,
    enrollment_id    uuid          NOT NULL REFERENCES enrollments (id),
    student_id       uuid          NOT NULL,
    document_type    varchar(32)   NOT NULL,
    version_number   integer       NOT NULL,
    file_id          uuid          NOT NULL,
    file_name        varchar(255)  NOT NULL,
    status           varchar(8)    NOT NULL CHECK (status IN ('PENDING', 'VALID', 'REFUSED')),
    rejection_reason varchar(1000),
    expires_at       date,
    uploaded_at      timestamptz   NOT NULL,
    CONSTRAINT uq_documents_version UNIQUE (enrollment_id, document_type, version_number),
    CHECK (status <> 'REFUSED' OR rejection_reason IS NOT NULL)
);

--changeset drissman:003-payments
CREATE TABLE installments (
    id              uuid PRIMARY KEY,
    organization_id uuid        NOT NULL,
    enrollment_id   uuid        NOT NULL REFERENCES enrollments (id),
    student_id      uuid        NOT NULL,
    rank            integer     NOT NULL CHECK (rank > 0),
    amount          bigint      NOT NULL CHECK (amount > 0),
    due_date        date        NOT NULL,
    paid_at         timestamptz,
    UNIQUE (enrollment_id, rank)
);
CREATE TABLE payments (
    id                 uuid PRIMARY KEY,
    organization_id    uuid        NOT NULL,
    site_id            uuid        NOT NULL,
    enrollment_id      uuid        NOT NULL REFERENCES enrollments (id),
    installment_id     uuid        NOT NULL REFERENCES installments (id),
    student_id         uuid        NOT NULL,
    amount             bigint      NOT NULL CHECK (amount > 0),
    method             varchar(20) NOT NULL CHECK (method IN ('ORANGE_MONEY', 'MTN_MOBILE_MONEY', 'CARD')),
    payer_phone        varchar(20),
    status             varchar(20) NOT NULL CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'UNALLOCATED')),
    order_id           varchar(100),
    provider_reference varchar(200),
    redirect_url       varchar(2000),
    failure_reason     varchar(1000),
    created_at         timestamptz NOT NULL,
    reconciled_at      timestamptz
);
CREATE INDEX idx_payments_enrollment ON payments (enrollment_id, created_at);
CREATE INDEX idx_payments_site ON payments (site_id, created_at);
-- Une échéance n'est jamais payée deux fois, et une inscription n'a qu'un paiement en cours.
CREATE UNIQUE INDEX uq_payments_succeeded ON payments (installment_id) WHERE status = 'SUCCEEDED';
CREATE UNIQUE INDEX uq_payments_pending ON payments (enrollment_id) WHERE status = 'PENDING';
-- File de suivi, sans donnée personnelle ni montant : elle permet de retrouver l'auto-école d'un ordre
-- quand le Kernel notifie (pas d'utilisateur connecté). Volontairement hors RLS.
CREATE TABLE payment_tracking (
    payment_id      uuid PRIMARY KEY REFERENCES payments (id),
    organization_id uuid        NOT NULL,
    order_id        varchar(100) UNIQUE,
    settled         boolean     NOT NULL DEFAULT false,
    checked_at      timestamptz NOT NULL,
    -- Paiement abandonné : on guette une confirmation tardive jusqu'à cette date.
    late_until      timestamptz
);
CREATE INDEX idx_payment_tracking ON payment_tracking (checked_at) WHERE NOT settled OR late_until IS NOT NULL;

--changeset drissman:003-evaluations
CREATE TABLE evaluations (
    id                uuid         NOT NULL,
    version_number    integer      NOT NULL,
    organization_id   uuid         NOT NULL,
    enrollment_id     uuid         NOT NULL REFERENCES enrollments (id),
    lesson_id         uuid         NOT NULL REFERENCES lessons (id),
    student_id        uuid         NOT NULL,
    instructor_id     uuid         NOT NULL,
    vehicle_knowledge numeric(4, 2) NOT NULL CHECK (vehicle_knowledge BETWEEN 0 AND 5),
    traffic           numeric(4, 2) NOT NULL CHECK (traffic BETWEEN 0 AND 8),
    parking           numeric(4, 2) NOT NULL CHECK (parking BETWEEN 0 AND 7),
    observations      varchar(2000),
    evaluated_at      timestamptz  NOT NULL,
    PRIMARY KEY (id, version_number),
    CONSTRAINT uq_evaluations_lesson UNIQUE (lesson_id, version_number)
);
CREATE INDEX idx_evaluations_enrollment ON evaluations (enrollment_id);

--changeset drissman:003-row-level-security splitStatements:false
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['auto_schools', 'sites', 'offers', 'quotes', 'enrollment_documents', 'installments',
        'payments', 'evaluations'] LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    END LOOP;
    FOREACH t IN ARRAY ARRAY['sites', 'offers', 'enrollment_documents', 'installments', 'payments',
        'evaluations'] LOOP
        EXECUTE format('CREATE POLICY tenant_isolation ON %I USING (organization_id = current_org())', t);
    END LOOP;
    FOREACH t IN ARRAY ARRAY['quotes', 'enrollment_documents', 'installments', 'payments', 'evaluations'] LOOP
        EXECUTE format('CREATE POLICY own_data ON %I USING (student_id = current_app_user())', t);
    END LOOP;
    CREATE POLICY tenant_isolation ON auto_schools USING (id = current_org());
    CREATE POLICY owner_access ON auto_schools USING (owner_id = current_app_user());
    CREATE POLICY platform_access ON auto_schools USING (current_setting('app.platform_admin', true) = 'true');
    -- Vitrine publique, en lecture seule.
    CREATE POLICY public_read ON auto_schools FOR SELECT USING (status = 'ACTIVE');
    CREATE POLICY public_read ON sites FOR SELECT USING (status = 'ACTIVE');
    CREATE POLICY public_read ON offers FOR SELECT USING (status = 'PUBLISHED');
END $$;
