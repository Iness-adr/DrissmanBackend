# Récapitulatif : événements de paiement

**Date :** 29 décembre 2026
**Branche :** `feature/payment-domain` (à partir du commit `8e97646`)
**État au moment de la rédaction :** terminé en local, sans commit ni push

## Demande

Créer les événements de domaine liés au paiement, les enregistrer dans l'Outbox existante et les tester, sans changer `Settlement`, `PaymentController`, le Kernel ni les endpoints.

## Résultat

| Événement | Quand | Rattaché à |
|---|---|---|
| `PaiementConfirme` | Chaque paiement encaissé et affecté à son échéance | Le paiement |
| `CreanceSoldee` | Le paiement qui ramène le solde à 0 | L'inscription |

**Contenu :**

- `PaiementConfirme` : identifiants du paiement, de l'inscription, de l'échéance, de l'élève et du site ; montant ; devise.
- `CreanceSoldee` : identifiants de l'inscription, de l'élève et du site ; montant total ; devise.

Ni le téléphone ni la référence du prestataire n'y figurent.

**Aucun événement** pour un paiement en attente, refusé, abandonné, au montant incorrect ou non affecté (`UNALLOCATED`).

## Fichiers créés

`docs/recap-evenements-paiement.md` (ce document). Aucune nouvelle classe : les événements s'ajoutent à `DomainEvent`, comme ceux des autres contextes.

## Fichiers modifiés

| Fichier | Changement |
|---|---|
| `domain/event/DomainEvent.java` | Contexte `FACTURATION` et les deux types |
| `application/service/PaymentService.java` | Émission dans `succeed` |
| `EnrollmentJourneyApiTest.java` (test) | 2 nouveaux tests et des contrôles dans 4 tests existants |
| `DocumentAndEvaluationApiTest.java` (test) | `CreanceSoldee` ajouté à la liste attendue |
| `docs/recap-settlement.md` | Référence du commit `8e97646` |

L'Outbox (port, adaptateur, table) n'a pas été modifiée : elle acceptait déjà ces événements.

## Décisions

- **Même transaction :** le paiement et ses événements sont enregistrés ensemble, ou pas du tout.
- **Échéances relues :** après l'enregistrement du paiement, sinon la dernière tranche paraîtrait encore impayée.
- **Paiement en une fois :** l'ordre est `CreanceSoldee`, puis `InscriptionValidee`.
- **Noms sans accents**, comme les événements existants.

## Tests exécutés (Java 21)

| Tests | Résultat |
|---|---|
| `SettlementTest`, `EnrollmentJourneyApiTest`, `DocumentAndEvaluationApiTest` | 26 réussis |
| Suite complète | **94 réussis, 0 échec** (92 avant) |

Cas vérifiés :

- huit notifications simultanées donnent un seul événement ;
- le contenu exact des deux événements ;
- `CreanceSoldee` seulement après la dernière tranche ;
- paiement en une seule fois ;
- aucun événement pour un paiement en attente, refusé, au montant incorrect ou en double ;
- une activation refusée annule aussi l'événement déjà écrit.

Les tests utilisent un faux Kernel.

## Erreurs corrigées

Aucune erreur de compilation ni de test. Un test existant attendait une liste exacte d'événements : il a été adapté avant l'exécution.

## Reste à faire

1. **Personnes 1 et 4 :** valider les noms et le contenu des événements avant qu'un autre module les utilise.
2. **Personne 4 :** relais vers Kafka. Les événements sont enregistrés, mais pas encore envoyés.
3. **`CommissionDue` et `RemboursementEffectué` :** prévus par la répartition, mais les commissions et les remboursements n'existent pas encore.
4. **Paiements déjà enregistrés :** ils ne reçoivent pas d'événement après coup.
5. **Montant incorrect non signalé au gérant (R1).**
6. **Documentation :** `module-paiement.md`, `remarques-paiement.md` (R6, R7) et les analyses décrivent le code d'avant ces changements.
