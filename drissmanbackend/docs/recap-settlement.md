# Récapitulatif : état global du règlement (`Settlement`)

**Date :** 29 décembre 2026
**Branche :** `feature/payment-domain` (à partir du commit `5054646`)
**État :** terminé, commit local `8e97646`, sans push

## Demande

Implémenter le bloc `Settlement` du plan validé, sans toucher aux événements, à l'Outbox, aux notifications ni au Kernel.

## Résultat

`GET /api/v1/enrollments/{enrollmentId}/account` renvoie un nouveau champ, `settlementStatus`.

| Situation | Valeur | Libellé |
|---|---|---|
| Brouillon, sans échéance | Champ absent | – |
| Rien de payé | `INITIATED` | Initié |
| Une partie payée | `PARTIALLY_SETTLED` | Partiellement soldé |
| Tout payé | `SETTLED` | Soldé |

**Exemple** avec deux tranches de 70 000 et 50 000 XAF : après la première, le solde est de 50 000 XAF et l'état est `PARTIALLY_SETTLED`.

## Fichiers créés

| Fichier | Rôle |
|---|---|
| `src/main/java/com/yowyob/DrissmanBackend/domain/model/Settlement.java` | Net dû, payé, solde et état global |
| `src/test/java/com/yowyob/DrissmanBackend/domain/model/SettlementTest.java` | 4 tests du calcul |

## Fichiers modifiés

| Fichier | Changement |
|---|---|
| `src/main/java/com/yowyob/DrissmanBackend/application/port/in/EnrollUseCase.java` | `Account` utilise `Settlement` |
| `src/main/java/com/yowyob/DrissmanBackend/adapter/in/web/EnrollmentViews.java` | Solde lu dans le domaine, nouveau champ affiché |
| `docs/api/drissman-openapi.yaml` | Champ documenté comme facultatif |
| `src/test/java/com/yowyob/DrissmanBackend/EnrollmentJourneyApiTest.java` | État vérifié aux quatre moments du parcours |

`PaymentController`, `PaymentService`, le Kernel, l'Outbox et les migrations n'ont pas changé.

## Décisions

- **Calculé, jamais stocké :** l'état vient des échéances payées, donc aucune migration.
- **Pas d'état « Annulé » :** l'argent versé est conservé pour la session suivante.
- **Pas d'état « En retard » :** le retard reste indiqué sur chaque échéance (`OVERDUE`).

## Tests exécutés (Java 21)

| Moment | Résultat |
|---|---|
| Suite complète avant modification | 88 réussis |
| `SettlementTest` seul | 4 réussis |
| `SettlementTest` et `EnrollmentJourneyApiTest` | 18 réussis |
| Suite complète à la fin | **92 réussis, 0 échec** |

Les tests utilisent un faux Kernel : rien n'a été vérifié avec le vrai.

## Erreurs corrigées

Aucune : ni erreur de compilation, ni test en échec.

## Reste à faire

1. Prévenir la Personne 1 (`EnrollUseCase` et `EnrollmentViews` sont partagés) et le frontend (nouveau champ).
2. Mettre à jour `remarques-paiement.md` (R6) et `module-paiement.md`, écrits avant ce développement.
3. Émettre `PaiementConfirme` et `CreanceSoldee` (étapes 4 à 6 du plan).
4. Signaler au gérant un paiement au montant incorrect (R1).
5. Intégrer les frais, avenants et remboursements au solde quand ils existeront.
