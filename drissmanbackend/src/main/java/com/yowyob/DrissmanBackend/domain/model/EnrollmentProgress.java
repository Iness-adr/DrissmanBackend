package com.yowyob.DrissmanBackend.domain.model;

/**
 * État d'avancement d'une inscription tel que l'élève le suit (EF-ELV-004).
 *
 * <p>Il est calculé, jamais stocké : il combine le statut de l'inscription ({@link EnrollmentStatus}) et celui du
 * dossier ({@link FileStatus}). Les deux restent séparés parce que l'activation ne dépend pas du dossier (décision
 * de l'équipe : l'inscription devient active au premier paiement confirmé, les pièces ne bloquent pas la
 * formation). Un statut unique ne pourrait donc pas dire à la fois « active » et « dossier incomplet ».
 *
 * <p>Libellés du cahier des charges : Brouillon, Soumis, Incomplet, Validé, Actif. « Refusé » n'existe pas : écarté
 * par l'équipe faute de cas d'usage, un dossier non conforme reste {@link #INCOMPLETE} avec un motif. Les états de
 * fin, absents de EF-ELV-004, sont ajoutés pour que chaque inscription ait un état.
 *
 * <p>Règles, dans l'ordre :
 * <ol>
 *   <li>une inscription close (résiliée ou terminée) affiche sa fin ;</li>
 *   <li>un brouillon reste un brouillon ;</li>
 *   <li>un dossier incomplet passe devant le reste, même si l'inscription est active : c'est le seul état qui
 *       demande une action de l'élève, avec le motif saisi par le secrétariat ;</li>
 *   <li>une inscription active affiche « Actif » ;</li>
 *   <li>sinon (soumise, en attente du premier paiement) : « Validé » si le dossier est complet, « Soumis »
 *       autrement.</li>
 * </ol>
 */
public enum EnrollmentProgress {
    /** Brouillon : l'élève n'a pas encore accepté les conditions. */
    DRAFT,
    /** Soumis : conditions acceptées, dossier pas encore examiné ou en cours de vérification. */
    SUBMITTED,
    /** Incomplet / Non conforme : pièce manquante, refusée ou expirée ; le motif est affiché à l'élève. */
    INCOMPLETE,
    /** Validé : toutes les pièces exigées sont valides, en attente du premier paiement. */
    VALIDATED,
    /** Actif : premier paiement confirmé, droits de formation ouverts. */
    ACTIVE,
    /** Résiliée par le gérant. */
    TERMINATED,
    /** Formation terminée. */
    COMPLETED;

    public static EnrollmentProgress of(EnrollmentStatus status, FileStatus file) {
        return switch (status) {
            case TERMINATED -> TERMINATED;
            case COMPLETED -> COMPLETED;
            case DRAFT -> DRAFT;
            case SUBMITTED, ACTIVE -> {
                if (file == FileStatus.INCOMPLETE) yield INCOMPLETE;
                if (status == EnrollmentStatus.ACTIVE) yield ACTIVE;
                yield file == FileStatus.COMPLETE ? VALIDATED : SUBMITTED;
            }
        };
    }
}
