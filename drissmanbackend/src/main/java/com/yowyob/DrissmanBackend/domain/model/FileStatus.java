package com.yowyob.DrissmanBackend.domain.model;

/**
 * Statut administratif du dossier de pièces (EF-SEC-001, EF-SEC-004, RM-SEC-002).
 *
 * <ul>
 *   <li>{@link #PENDING} : rien encore examiné ;</li>
 *   <li>{@link #UNDER_REVIEW} : « En vérification », une pièce déposée attend l'avis du secrétariat ;</li>
 *   <li>{@link #INCOMPLETE} : « Incomplet / Non conforme » (EF-SEC-004), toujours avec un motif ;</li>
 *   <li>{@link #COMPLETE} : « Complet », c'est-à-dire « Validé » du cahier des charges.</li>
 * </ul>
 *
 * Pas de statut « Refusé » : écarté par l'équipe faute de cas d'usage, alors que EF-ELV-004, EF-SEC-001 et le
 * diagramme d'états le citent. Ce que l'élève voit est calculé par {@link EnrollmentProgress}.
 */
public enum FileStatus { PENDING, UNDER_REVIEW, INCOMPLETE, COMPLETE }
