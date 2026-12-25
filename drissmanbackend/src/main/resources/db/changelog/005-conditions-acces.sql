--liquibase formatted sql

-- Conditions légales d'accès par catégorie de permis (EF-VIS-004) : âge minimum, affiché avec les offres.
-- Ajoutées par une nouvelle version du référentiel ; la version 1 reste intacte (RM-003).
--
-- Valeurs fournies par l'équipe (25/12/2026), aucune source du projet ne les fixant :
--   A : 16 ans, motocyclettes
--   B : 18 ans, voitures particulières (9 places au plus) et utilitaires légers (3 500 kg au plus)
--   C : 20 ans, utilitaires lourds (plus de 3 500 kg)
--   D : 21 ans, transport de personnes (plus de 9 places)
-- Les sources en ligne se contredisent (18 ans pour A, 21 ans pour C selon certaines) : garder une référence au
-- texte officiel du Ministère des Transports (MINT) quand il sera disponible.
-- Pour corriger : insérer une nouvelle version, ne jamais modifier une version existante.

--changeset drissman:005-minimum-age
ALTER TABLE document_requirements ADD COLUMN minimum_age integer CHECK (minimum_age BETWEEN 14 AND 30);

--changeset drissman:005-minimum-age-v2
INSERT INTO document_requirements (licence_category, version_number, documents, effective_from, minimum_age)
SELECT r.licence_category, r.version_number + 1, r.documents, r.effective_from, a.minimum_age
FROM document_requirements r
JOIN (VALUES ('A', 16), ('B', 18), ('C', 20), ('D', 21)) AS a (licence_category, minimum_age)
    ON a.licence_category = r.licence_category
WHERE r.version_number = (SELECT max(version_number) FROM document_requirements x
                          WHERE x.licence_category = r.licence_category);
