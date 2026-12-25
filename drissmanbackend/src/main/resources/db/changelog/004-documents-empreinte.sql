--liquibase formatted sql

-- Empreinte SHA-256 des pièces (DOM-06) : un redépôt du même fichier ne crée pas de nouvelle version.
-- Nulle pour les pièces déposées avant cette migration.

--changeset drissman:004-documents-sha256
ALTER TABLE enrollment_documents ADD COLUMN sha256 char(64) CHECK (sha256 ~ '^[0-9a-f]{64}$');
CREATE INDEX idx_documents_sha256 ON enrollment_documents (enrollment_id, document_type, sha256);
