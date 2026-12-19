# Contrat d’API DRISSMAN : liste des endpoints

158 opérations, base `/api/v1`. Le détail (champs, erreurs, schémas) est dans `drissman-openapi.yaml`.

✅ = déjà implémenté dans le backend.

⚠️ = dépend d’une décision non confirmée, voir la fin du document.

## Contexte et profil

Utilisateur connecté, profil et notifications. DRISSMAN relaie vers le Kernel.

| Endpoint | Rôle | Acteurs | Exigences | Phase |
|---|---|---|---|---|
| `GET /me/context` | Lire mes rôles, sites et habilitations ✅ | TOUT_UTILISATEUR_CONNECTE | MON-001 EXT-001 SEC-001 GER-001 SADM-001 | MVP |
| `GET /me/profile` | Lire mon profil ✅ | TOUT_UTILISATEUR_CONNECTE | ELV-001 | MVP |
| `PATCH /me/profile` | Modifier mes coordonnées ✅ | TOUT_UTILISATEUR_CONNECTE | ELV-001 | MVP |
| `PUT /me/profile/photo` | Remplacer ma photo | TOUT_UTILISATEUR_CONNECTE | ELV-001 | MVP |
| `GET /me/notifications` | Lister mes notifications | TOUT_UTILISATEUR_CONNECTE | ELV-001 SG-008 | MVP |
| `GET /me/notification-preferences` | Lire mes préférences de notification | TOUT_UTILISATEUR_CONNECTE | ELV-001 | MVP |
| `PUT /me/notification-preferences` | Modifier mes préférences de notification | TOUT_UTILISATEUR_CONNECTE | ELV-001 | MVP |

## Vitrine

Recherche publique. Seuls les sites actifs et les offres publiées sont visibles.

| Endpoint | Rôle | Acteurs | Exigences | Phase |
|---|---|---|---|---|
| `GET /public/licence-categories` | Lister les catégories de permis et l’âge minimum | VISITEUR | VIS-004 | MVP |
| `GET /public/sites` | Rechercher des sites par position ou par ville ✅ | VISITEUR | VIS-001 VIS-004 EXT-004 | MVP |
| `GET /public/organizations/{organizationId}/sites` | Lister les sites actifs d’une auto-école ✅ | VISITEUR | VIS-002 | MVP |
| `GET /public/sites/{siteId}` | Consulter la fiche d’un site ✅ | VISITEUR | VIS-003 | MVP |
| `GET /public/sites/{siteId}/offers` | Lister les offres publiées d’un site ✅ | VISITEUR | VIS-004 VIS-005 | MVP |
| `GET /public/offers/{offerId}` | Consulter une offre publiée ✅ | VISITEUR | VIS-005 | MVP |
| `GET /public/offer-comparisons` | Comparer des offres ✅ | VISITEUR | VIS-006 | MVP |
| `GET /public/sites/{siteId}/reviews` | Lire les avis d’un site | VISITEUR | VIS-007 | SEMESTRE_2 |

## Organisation et accès

Auto-écoles, sites, affectations et délégations.

| Endpoint | Rôle | Acteurs | Exigences | Phase |
|---|---|---|---|---|
| `POST /organizations` | Enregistrer une auto-école ✅ | TOUT_UTILISATEUR_CONNECTE | SG-001 | MVP |
| `GET /organizations/{organizationId}` | Consulter une auto-école ✅ | SUPER_GERANT, SUPER_ADMIN | SG-001 SADM-002 | MVP |
| `POST /organizations/{organizationId}/documents` | Déposer un justificatif d’agrément | SUPER_GERANT | SG-001 | MVP |
| `GET /organizations/{organizationId}/documents` | Lister les justificatifs d’agrément | SUPER_GERANT, SUPER_ADMIN | SG-001 SADM-002 | MVP |
| `GET /organization-documents/{documentId}/content` | Ouvrir un justificatif d’agrément | SUPER_GERANT, SUPER_ADMIN | SADM-002 | MVP |
| `GET /organizations/{organizationId}/sites` | Lister les sites de mon organisation ✅ | SUPER_GERANT | SG-002 | MVP |
| `POST /organizations/{organizationId}/sites` | Créer un site ✅ | SUPER_GERANT | SG-002 | MVP |
| `GET /sites/{siteId}` | Consulter un site ✅ | SECRETAIRE, GERANT, SUPER_GERANT | GER-001 SG-002 | MVP |
| `PATCH /sites/{siteId}` | Modifier les informations d’un site ✅ | GERANT, SUPER_GERANT | GER-001 SG-002 | MVP |
| `GET /sites/{siteId}/assignments` | Lister le personnel d’un site ✅ | GERANT, SUPER_GERANT | GER-002 SG-003 | MVP |
| `PUT /sites/{siteId}/instructors/{instructorId}/licence-categories` | Définir les permis qu’un moniteur peut enseigner ✅ | GERANT | GER-002 | MVP |
| `POST /sites/{siteId}/assignments` | Inviter un membre du personnel ✅ | GERANT, SUPER_GERANT | SG-003 GER-002 | MVP |
| `POST /assignments/{assignmentId}/revocation` | Révoquer une affectation ✅ | SUPER_GERANT | SG-003 | MVP |
| `POST /organizations/{organizationId}/delegations` | Accorder une délégation temporaire | SUPER_GERANT | SG-003 | SEMESTRE_2 |
| `GET /organizations/{organizationId}/delegations` | Lister les délégations | SUPER_GERANT | SG-003 | SEMESTRE_2 |
| `POST /delegations/{delegationId}/revocation` | Révoquer une délégation | SUPER_GERANT | SG-003 | SEMESTRE_2 |
| `GET /admin/organizations` | Lister les auto-écoles à instruire ✅ | SUPER_ADMIN | SADM-002 SADM-003 | MVP |
| `POST /admin/organizations/{organizationId}/decisions` | Approuver, rejeter, suspendre ou réactiver ✅ | SUPER_ADMIN | SADM-002 SADM-003 | MVP |
| `GET /admin/role-assignments` | Lister les rôles de haut niveau | SUPER_ADMIN | SADM-004 | MVP |
| `POST /admin/role-assignments` | Attribuer un rôle de haut niveau | SUPER_ADMIN | SADM-004 | MVP |
| `POST /admin/role-assignments/{roleAssignmentId}/revocation` | Révoquer un rôle de haut niveau | SUPER_ADMIN | SADM-004 | MVP |
| `POST /admin/accounts/{userId}/decisions` | Suspendre ou réactiver un compte ⚠️ | SUPER_ADMIN | SADM-003 | SEMESTRE_2 |

## Catalogue

Offres de formation et pièces exigées. Une offre publiée est figée jusqu’à son échéance ou son retrait.

| Endpoint | Rôle | Acteurs | Exigences | Phase |
|---|---|---|---|---|
| `GET /sites/{siteId}/offers` | Lister les offres du site ✅ | SECRETAIRE, GERANT, SUPER_GERANT | GER-003 | MVP |
| `POST /sites/{siteId}/offers` | Créer une offre en brouillon ✅ | GERANT, SUPER_GERANT | GER-003 GER-004 | MVP |
| `GET /offers/{offerId}` | Consulter une offre ✅ | SECRETAIRE, GERANT, SUPER_GERANT | GER-003 | MVP |
| `PUT /offers/{offerId}` | Modifier une offre en brouillon ✅ | GERANT, SUPER_GERANT | GER-003 GER-004 | MVP |
| `POST /offers/{offerId}/publication` | Publier une offre ✅ | GERANT, SUPER_GERANT | GER-003 | MVP |
| `POST /offers/{offerId}/withdrawal` | Retirer une offre de la vente ✅ | GERANT, SUPER_GERANT | GER-003 | MVP |
| `GET /offers/{offerId}/versions` | Lire l’historique des versions ✅ | GERANT, SUPER_GERANT | GER-003 | MVP |
| `POST /offers/{offerId}/versions` | Créer une nouvelle version ✅ | GERANT, SUPER_GERANT | GER-003 | MVP |
| `GET /document-requirements` | Lister les pièces exigées par permis ✅ | TOUT_UTILISATEUR_CONNECTE | SEC-002 ELV-003 | MVP |
| `POST /admin/licence-categories/{licenceCode}/document-requirements` | Publier une nouvelle liste de pièces ⚠️ | SUPER_ADMIN | SEC-002 SADM-006 | MVP |

## Inscription

Devis, dossier, pièces, contrat, quotas et avenants. Une inscription ne crée aucune séance.

| Endpoint | Rôle | Acteurs | Exigences | Phase |
|---|---|---|---|---|
| `POST /quotes` | Obtenir un devis ✅ | TOUT_UTILISATEUR_CONNECTE | L1.3 | MVP |
| `GET /quotes/{quoteId}` | Relire mon devis ✅ | ELEVE | L1.3 | MVP |
| `POST /enrollments` | Ouvrir un dossier d’inscription ✅ | TOUT_UTILISATEUR_CONNECTE | VIS-008 | MVP |
| `GET /me/enrollments` | Lister mes inscriptions ✅ | ELEVE | ELV-004 | MVP |
| `GET /enrollments/{enrollmentId}` | Suivre une inscription ✅ | ELEVE, SECRETAIRE, GERANT, SUPER_GERANT | ELV-004 SEC-001 | MVP |
| `GET /enrollments/{enrollmentId}/documents` | Voir les pièces déposées et manquantes ✅ | ELEVE, SECRETAIRE, GERANT | ELV-004 SEC-002 | MVP |
| `POST /enrollments/{enrollmentId}/documents` | Déposer ou remplacer une pièce ✅ | ELEVE | ELV-003 | MVP |
| `GET /enrollment-documents/{documentId}/content` | Ouvrir une pièce ✅ | ELEVE, SECRETAIRE, GERANT, SUPER_GERANT | SEC-002 | MVP |
| `POST /enrollments/{enrollmentId}/submission` | Accepter les conditions et soumettre ✅ | ELEVE | ELV-002 | MVP |
| `GET /sites/{siteId}/enrollments` | Lister les dossiers du site ✅ | SECRETAIRE, GERANT, SUPER_GERANT | SEC-001 GER-005 GER-014 | MVP |
| `POST /enrollment-documents/{documentId}/decisions` | Valider ou rejeter une pièce ✅ | SECRETAIRE | SEC-003 | MVP |
| `POST /enrollments/{enrollmentId}/file-decisions` | Déclarer le dossier complet ou incomplet ✅ | SECRETAIRE | SEC-004 | MVP |
| `PUT /enrollments/{enrollmentId}/instructor` | Affecter un moniteur à l’élève ✅ | GERANT | GER-002 | MVP |
| `GET /enrollments/{enrollmentId}/contract` | Consulter le contrat et ses avenants ✅ | ELEVE, GERANT, SUPER_GERANT | ELV-005 | MVP |
| `GET /enrollments/{enrollmentId}/quotas` | Consulter les minutes, les séances faites et les absences ✅ | ELEVE, MONITEUR, GERANT, SUPER_GERANT | ELV-005 | MVP |
| `POST /enrollments/{enrollmentId}/change-requests` | Demander un changement d’offre ou de site ⚠️ | ELEVE | ELV-006 | SEMESTRE_2 |
| `GET /sites/{siteId}/change-requests` | Lister les demandes de changement | GERANT | GER-006 | SEMESTRE_2 |
| `POST /change-requests/{changeRequestId}/rejection` | Refuser une demande de changement | GERANT | GER-006 | SEMESTRE_2 |
| `POST /enrollments/{enrollmentId}/amendments` | Établir un avenant | GERANT | GER-006 | SEMESTRE_2 |
| `POST /amendments/{amendmentId}/approval` | Approuver un avenant | GERANT | GER-006 | SEMESTRE_2 |
| `POST /amendments/{amendmentId}/answer` | Accepter ou refuser un avenant ⚠️ | ELEVE | ELV-006 | SEMESTRE_2 |
| `POST /enrollments/{enrollmentId}/termination` | Annuler une inscription ✅ | GERANT, SUPER_GERANT | GER-006 | MVP |

## Finance

Échéances, paiements, frais et commissions. Aucun droit n’est ouvert sur un simple retour du navigateur.

| Endpoint | Rôle | Acteurs | Exigences | Phase |
|---|---|---|---|---|
| `GET /enrollments/{enrollmentId}/account` | Consulter l’échéancier et le solde ✅ | ELEVE, GERANT, SUPER_GERANT | ELV-007 | MVP |
| `GET /enrollments/{enrollmentId}/payments` | Lister les paiements d’une inscription ✅ | ELEVE, GERANT, SUPER_GERANT | ELV-009 | MVP |
| `POST /enrollments/{enrollmentId}/payments` | Payer une échéance ✅ | ELEVE | ELV-008 | MVP |
| `GET /payments/{paymentId}` | Consulter le statut vérifié d’un paiement ✅ | ELEVE, GERANT, SUPER_GERANT | ELV-008 | MVP |
| `GET /payments/{paymentId}/receipt` | Télécharger un reçu | ELEVE, GERANT | ELV-009 | MVP |
| `GET /sites/{siteId}/payments` | Suivre les encaissements du site ✅ | GERANT, SUPER_GERANT | GER-007 | APRES_MVP |
| `GET /sites/{siteId}/receivables` | Suivre les échéances à venir et les retards | GERANT, SUPER_GERANT | GER-007 | APRES_MVP |
| `GET /enrollments/{enrollmentId}/invoices` | Lister les factures | ELEVE, GERANT, SUPER_GERANT | ELV-009 | APRES_MVP |
| `POST /enrollments/{enrollmentId}/charges` | Ajouter des frais justifiés | GERANT | GER-007 | SEMESTRE_2 |
| `GET /admin/commission-schedules` | Lire les barèmes de commission | SUPER_ADMIN | SADM-006 | APRES_MVP |
| `POST /admin/commission-schedules` | Créer un barème futur | SUPER_ADMIN | SADM-006 | APRES_MVP |
| `GET /admin/commissions` | Suivre les commissions ⚠️ | SUPER_ADMIN | SADM-007 | APRES_MVP |

## Planning et flotte

Séances planifiées par le gérant, absences, moniteurs et véhicules.

| Endpoint | Rôle | Acteurs | Exigences | Phase |
|---|---|---|---|---|
| `GET /sites/{siteId}/available-slots` | Chercher des créneaux compatibles ✅ ⚠️ | GERANT | GER-008 | MVP |
| `GET /sites/{siteId}/lessons` | Consulter le planning du site ✅ | GERANT, SUPER_GERANT | GER-009 GER-010 | MVP |
| `POST /sites/{siteId}/lessons` | Planifier une séance ✅ | GERANT | GER-009 | MVP |
| `GET /me/lessons` | Consulter mon planning ✅ | ELEVE, MONITEUR | ELV-014 MON-002 | MVP |
| `GET /lessons/{lessonId}` | Consulter une séance ✅ | ELEVE, MONITEUR, GERANT, SUPER_GERANT | ELV-014 MON-002 | MVP |
| `POST /lessons/{lessonId}/absence-reports` | Prévenir d’une absence ✅ | ELEVE, MONITEUR | ELV-015 GER-010 | MVP |
| `GET /sites/{siteId}/absence-reports` | Lister les absences signalées ✅ | GERANT, SUPER_GERANT | GER-010 | MVP |
| `POST /lessons/{lessonId}/cancellation` | Annuler une séance ✅ | GERANT | GER-010 | MVP |
| `POST /lessons/{lessonId}/rescheduling` | Replanifier une séance ✅ | GERANT | GER-010 | MVP |
| `POST /lessons/{lessonId}/start` | Démarrer une séance ✅ | MONITEUR | MON-004 | APRES_MVP |
| `POST /lessons/{lessonId}/completion` | Clôturer une séance et décompter les minutes ✅ ⚠️ | MONITEUR | MON-004 | APRES_MVP |
| `POST /lessons/{lessonId}/no-show` | Constater l’absence de l’élève ✅ | MONITEUR | MON-005 | APRES_MVP |
| `GET /instructors/{instructorId}/availability` | Lire les plages d’un moniteur ✅ | MONITEUR, GERANT | GER-002 | MVP |
| `PUT /instructors/{instructorId}/availability` | Définir les plages d’un moniteur sur un site ✅ | GERANT | GER-002 | MVP |
| `POST /instructors/{instructorId}/unavailabilities` | Enregistrer un congé ou une maladie ✅ | GERANT | GER-002 | MVP |
| `GET /sites/{siteId}/vehicles` | Lister les véhicules du site ✅ | GERANT, SUPER_GERANT | GER-012 SG-005 | MVP |
| `POST /sites/{siteId}/vehicles` | Enregistrer un véhicule ✅ | GERANT | GER-012 | MVP |
| `PUT /vehicles/{vehicleId}` | Modifier un véhicule ✅ | GERANT | GER-012 | MVP |
| `GET /vehicles/{vehicleId}` | Consulter un véhicule ✅ | GERANT, SUPER_GERANT | GER-012 | MVP |
| `POST /vehicles/{vehicleId}/unavailabilities` | Déclarer une maintenance ✅ | GERANT | GER-012 | MVP |
| `DELETE /unavailabilities/{unavailabilityId}` | Annuler une indisponibilité ✅ | GERANT | GER-002 GER-012 | MVP |
| `PUT /enrollments/{enrollmentId}/pickup-point` | Définir le point de prise en charge | GERANT | GER-011 | SEMESTRE_2 |
| `GET /lessons/{lessonId}/itinerary` | Consulter l’itinéraire de prise en charge | MONITEUR, GERANT | MON-003 EXT-004 | SEMESTRE_2 |
| `POST /sites/{siteId}/route-plans` | Calculer la tournée d’un moniteur | GERANT | GER-011 EXT-004 | SEMESTRE_2 |
| `PUT /vehicles/{vehicleId}/tracking` | Activer, suspendre ou arrêter le suivi GPS | GERANT | GER-013 | SEMESTRE_2 |
| `PUT /me/tracking-consent` | Donner ou retirer mon consentement GPS | MONITEUR | RM-013 | SEMESTRE_2 |
| `GET /sites/{siteId}/vehicle-positions` | Voir les dernières positions du site | GERANT | GER-013 | SEMESTRE_2 |
| `GET /organizations/{organizationId}/vehicle-positions` | Voir les dernières positions de l’organisation | SUPER_GERANT | SG-005 | SEMESTRE_2 |

## Formation théorique

Modules, supports, questions et quiz. Théorie et pratique placées juste après le MVP.

| Endpoint | Rôle | Acteurs | Exigences | Phase |
|---|---|---|---|---|
| `GET /sites/{siteId}/theory-modules` | Lister les modules du site | MONITEUR, SECRETAIRE, GERANT | SEC-005 | APRES_MVP |
| `POST /sites/{siteId}/theory-modules` | Créer un module et ses chapitres | SECRETAIRE | SEC-005 | APRES_MVP |
| `GET /theory-modules/{moduleId}` | Consulter un module | ELEVE, MONITEUR, SECRETAIRE, GERANT | SEC-005 ELV-010 | APRES_MVP |
| `PUT /theory-modules/{moduleId}` | Réorganiser un module | SECRETAIRE | SEC-005 | APRES_MVP |
| `GET /theory-modules/{moduleId}/materials` | Lister les supports d’un module | ELEVE, MONITEUR, SECRETAIRE | ELV-010 | APRES_MVP |
| `POST /theory-modules/{moduleId}/materials` | Ajouter un support | MONITEUR, SECRETAIRE | SEC-006 MON-010 | APRES_MVP |
| `GET /materials/{materialId}/content` | Lire un support | ELEVE, MONITEUR, SECRETAIRE | ELV-010 | APRES_MVP |
| `GET /sites/{siteId}/materials` | Lister les supports à relire | MONITEUR, SECRETAIRE | SEC-007 MON-010 | APRES_MVP |
| `POST /materials/{materialId}/versions` | Déposer une nouvelle version | MONITEUR, SECRETAIRE | SEC-006 SEC-007 | APRES_MVP |
| `POST /materials/{materialId}/publication` | Publier un support | SECRETAIRE | SEC-006 SEC-007 | APRES_MVP |
| `POST /materials/{materialId}/return` | Renvoyer un support avec observations | SECRETAIRE | SEC-007 | APRES_MVP |
| `POST /materials/{materialId}/archival` | Archiver un support | SECRETAIRE | SEC-006 | APRES_MVP |
| `GET /sites/{siteId}/questions` | Lister les questions | SECRETAIRE | SEC-008 | APRES_MVP |
| `POST /sites/{siteId}/questions` | Créer une question | SECRETAIRE | SEC-008 | APRES_MVP |
| `POST /questions/{questionId}/versions` | Modifier une question (nouvelle version) | SECRETAIRE | SEC-008 | APRES_MVP |
| `GET /enrollments/{enrollmentId}/theory-progress` | Suivre la progression théorique | ELEVE, MONITEUR, GERANT | ELV-010 ELV-012 MON-006 GER-014 | APRES_MVP |
| `PUT /enrollments/{enrollmentId}/reading-positions/{materialId}` | Mémoriser la position de lecture | ELEVE | ELV-010 | APRES_MVP |
| `POST /enrollments/{enrollmentId}/quiz-attempts` | Commencer un quiz ou un examen blanc | ELEVE | ELV-011 | APRES_MVP |
| `GET /enrollments/{enrollmentId}/quiz-attempts` | Lister les tentatives et les notes | ELEVE, MONITEUR, GERANT | ELV-012 MON-006 | APRES_MVP |
| `POST /quiz-attempts/{attemptId}/submission` | Soumettre les réponses | ELEVE | ELV-011 | APRES_MVP |
| `GET /quiz-attempts/{attemptId}` | Consulter une correction | ELEVE, MONITEUR | ELV-012 | APRES_MVP |

## Formation pratique

Évaluations sur trois axes et avis du moniteur. Théorie et pratique placées juste après le MVP.

| Endpoint | Rôle | Acteurs | Exigences | Phase |
|---|---|---|---|---|
| `POST /lessons/{lessonId}/evaluation` | Évaluer une séance réalisée ✅ | MONITEUR | MON-007 | APRES_MVP |
| `POST /evaluations/{evaluationId}/corrections` | Rectifier une évaluation avec motif ✅ | MONITEUR | MON-007 | APRES_MVP |
| `GET /enrollments/{enrollmentId}/evaluations` | Suivre la progression pratique ✅ | ELEVE, MONITEUR, GERANT | ELV-016 MON-008 GER-014 | APRES_MVP |
| `POST /enrollments/{enrollmentId}/instructor-opinions` | Donner l’avis d’aptitude à l’examen | MONITEUR | MON-009 | APRES_MVP |
| `GET /enrollments/{enrollmentId}/instructor-opinions` | Lire les avis d’aptitude | ELEVE, MONITEUR, GERANT | ELV-017 GER-014 | APRES_MVP |

## Examens officiels

Sessions, présentation des candidats et résultats du MINT.

| Endpoint | Rôle | Acteurs | Exigences | Phase |
|---|---|---|---|---|
| `GET /organizations/{organizationId}/exam-sessions` | Lister les sessions d’examen | GERANT, SUPER_GERANT | SG-006 EXT-003 | SEMESTRE_2 |
| `POST /organizations/{organizationId}/exam-sessions` | Enregistrer une session | SUPER_GERANT | SG-006 EXT-003 | SEMESTRE_2 |
| `GET /exam-sessions/{sessionId}` | Consulter une session | GERANT, SUPER_GERANT | SG-006 | SEMESTRE_2 |
| `PUT /exam-sessions/{sessionId}` | Modifier une session | SUPER_GERANT | SG-006 | SEMESTRE_2 |
| `GET /enrollments/{enrollmentId}/exam-eligibility` | Vérifier les conditions d’examen | ELEVE, MONITEUR, GERANT | ELV-017 GER-014 | SEMESTRE_2 |
| `POST /exam-sessions/{sessionId}/presentations` | Présenter un candidat | GERANT | GER-014 | SEMESTRE_2 |
| `POST /exam-sessions/{sessionId}/result-imports` | Importer les résultats du MINT | SUPER_GERANT | SG-007 EXT-003 | SEMESTRE_2 |
| `GET /result-imports/{importId}` | Prévisualiser un import | SUPER_GERANT | SG-007 | SEMESTRE_2 |
| `POST /result-imports/{importId}/publication` | Publier les résultats vérifiés | SUPER_GERANT | SG-008 | SEMESTRE_2 |
| `GET /enrollments/{enrollmentId}/exam-results` | Consulter les résultats publiés | ELEVE, GERANT, SUPER_GERANT | ELV-018 | SEMESTRE_2 |

## Avis et supervision

Avis des élèves, tableaux de bord, litiges et audit.

| Endpoint | Rôle | Acteurs | Exigences | Phase |
|---|---|---|---|---|
| `POST /enrollments/{enrollmentId}/review` | Donner mon avis ⚠️ | ELEVE | ELV-019 | SEMESTRE_2 |
| `POST /reviews/{reviewId}/reports` | Signaler un avis ⚠️ | TOUT_UTILISATEUR_CONNECTE | SADM-005 | SEMESTRE_2 |
| `GET /admin/reviews` | Lister les avis signalés | SUPER_ADMIN | SADM-005 | SEMESTRE_2 |
| `POST /admin/reviews/{reviewId}/moderation-decisions` | Maintenir ou masquer un avis | SUPER_ADMIN | SADM-005 | SEMESTRE_2 |
| `GET /sites/{siteId}/dashboard` | Tableau de bord du site | GERANT, SUPER_GERANT | GER-001 GER-007 | APRES_MVP |
| `GET /organizations/{organizationId}/dashboard` | Tableau de bord de l’organisation | SUPER_GERANT | SG-004 | APRES_MVP |
| `GET /admin/dashboard` | Tableau de bord de la plateforme | SUPER_ADMIN | SADM-008 | APRES_MVP |
| `GET /admin/disputes` | Lister les litiges ⚠️ | SUPER_ADMIN | SADM-008 | SEMESTRE_2 |
| `POST /admin/disputes/{disputeId}/resolution` | Arbitrer un litige | SUPER_ADMIN | SADM-008 | SEMESTRE_2 |
| `POST /admin/access-justifications` | Justifier un accès exceptionnel | SUPER_ADMIN | SADM-001 SADM-008 | MVP |
| `GET /admin/audit-events` | Consulter le journal d’audit | SUPER_ADMIN | SADM-001 RM-002 | APRES_MVP |

## Intégrations

Appels reçus des systèmes externes. Jamais appelés par Next.js.

| Endpoint | Rôle | Acteurs | Exigences | Phase |
|---|---|---|---|---|
| `POST /integrations/payment-notifications` | Recevoir une notification de paiement ✅ ⚠️ | SYSTEME_EXTERNE | EXT-002 RM-009 | MVP |
| `POST /integrations/vehicle-positions` | Recevoir des positions GPS ⚠️ | SYSTEME_EXTERNE | EXT-005 RM-013 | SEMESTRE_2 |

## Décisions à confirmer

| Endpoint | Hypothèse retenue |
|---|---|
| `POST /admin/accounts/{userId}/decisions` | Aucun endpoint Kernel trouvé pour suspendre un compte : à confirmer avec l’équipe Kernel. |
| `POST /admin/licence-categories/{licenceCode}/document-requirements` | Liste de base gérée par le super-administrateur, complétée par le gérant dans son offre. |
| `POST /enrollments/{enrollmentId}/change-requests` | Prend effet après paiement de la différence. Une offre moins chère est refusée, faute de règle de remboursement. |
| `POST /amendments/{amendmentId}/answer` | Prend effet après paiement de la différence. Une offre moins chère est refusée, faute de règle de remboursement. |
| `GET /admin/commissions` | Les règles de taxe et d’arrondi ne sont pas définies par le CDC. |
| `GET /sites/{siteId}/available-slots` | L’élève ne saisit pas de disponibilités (EF-ELV-013 non repris) : écart au CDC à faire valider. |
| `POST /lessons/{lessonId}/completion` | Durée décomptée : celle prévue au planning, pas la durée réelle. |
| `POST /enrollments/{enrollmentId}/review` | Note de 1 à 5 : échelle non fixée par le CDC. |
| `POST /reviews/{reviewId}/reports` | Le CDC ne dit pas qui signale : tout utilisateur connecté. |
| `GET /admin/disputes` | Le CDC ne dit pas qui ouvre un litige : seul l’arbitrage est prévu ici. |
| `POST /integrations/payment-notifications` | RM-009 exige une signature, non documentée par le Kernel. Relecture serveur en attendant. Format réel du corps à confirmer. |
| `POST /integrations/vehicle-positions` | Authentification et format à fixer avec le fournisseur GPS. |
