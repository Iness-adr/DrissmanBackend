# drissmanbackend

Projet généré par Yowyob Initializr.

## Stack

- Java 21
- Spring Boot 4.0.6
- Architecture hexagonale
- Web: webflux
- Persistence: r2dbc
- Features: postgresql,liquibase,openapi,actuator,kafka,elasticsearch,kernel-client,kernel-module,docker,redis

## Démarrer

```bash
cp .env.example .env
docker compose up --build        # application et PostgreSQL
```

Ou, pour lancer l'application hors conteneur :

```bash
docker compose up -d postgres
mvn spring-boot:run              # lit .env
```

- Santé : `http://localhost:8080/actuator/health` ; Swagger : `http://localhost:8080/swagger-ui.html`
- Tests : `mvn verify`. Docker doit être démarré : les tests d'intégration lancent un vrai PostgreSQL.
- Le rôle PostgreSQL de l'application doit rester **ordinaire** : un superutilisateur contourne l'isolation
  entre auto-écoles. L'application l'écrit en erreur dans son journal au démarrage.

## Contrat d'API

La référence est [`docs/api/drissman-openapi.yaml`](docs/api/drissman-openapi.yaml), résumée dans
[`docs/api/drissman-endpoints.md`](docs/api/drissman-endpoints.md). Les opérations déjà servies portent
`x-implemented: true`. Les tests échouent si le code et le contrat divergent.

## Sécurité et permissions

Le Kernel authentifie ; DRISSMAN vérifie la signature, l'émetteur et l'expiration du jeton, puis applique
`permission × organisation × site`. L'organisation et le site viennent du jeton.

**Propriétaire (super-gérant).** La personne qui crée une auto-école par `POST /organizations` en devient
propriétaire. Elle a tous les droits sur tous les sites de cette auto-école, sans permission dans son jeton, et peut
nommer des gérants. Si elle possède plusieurs auto-écoles, elle choisit avec l'en-tête `X-Organization-Id` ; cet
en-tête est refusé ou sans effet pour toute auto-école qui n'est pas la sienne. Le propriétaire n'est pas
super-administrateur : l'auto-école n'apparaît dans la vitrine qu'après approbation par la plateforme.

Pour les autres, ces permissions doivent être déclarées dans le Kernel et attribuées aux rôles, sinon l'API répond
403 (ou 404 pour l'exécution d'une séance) :

| Permission | Rôle prévu | Donne accès à |
| --- | --- | --- |
| `drissman:lesson:read` | Gérant | planning et quotas du site |
| `drissman:lesson:plan` | Gérant | planifier, déplacer, annuler, chercher un créneau, lire les absences |
| `drissman:lesson:execute` | Moniteur | démarrer, clôturer, constater une absence, évaluer (ses séances seulement) |
| `drissman:fleet:manage` | Gérant | véhicules et maintenances |
| `drissman:staff:manage` | Gérant | personnel (sauf nommer un gérant), permis enseignés, plages, congés |
| `drissman:offer:manage` | Gérant | offres du site |
| `drissman:enrollment:read` | Gérant, secrétaire | inscriptions du site, avec le compte et les paiements de chacune |
| `drissman:enrollment:manage` | Gérant | affecter un moniteur, annuler une inscription, suivre les encaissements du site |
| `drissman:document:review` | Secrétaire | valider les pièces du dossier d'examen |
| `drissman:platform:manage` | Super-administrateur | approuver ou suspendre une auto-école |

L'élève n'a besoin d'aucune permission : il accède à ses propres données. La vitrine `/public/**` se lit sans jeton.

## Inscription et paiement

1. L'élève demande un devis, crée son inscription, la confirme, puis paie la première échéance.
2. DRISSMAN réserve la place et crée l'ordre de paiement dans le Kernel.
3. Sur notification, ou au plus tard à la vérification régulière (`drissman.payment.check-delay`), DRISSMAN **relit
   l'ordre dans le Kernel** et compare montant et devise. La notification seule ne prouve rien.
4. Ordre payé : l'inscription est activée et les minutes créditées, dans une seule transaction et une seule fois.
   Ordre refusé ou abandonné après 24 h : la place est libérée.
5. Un paiement abandonné reste vérifié toutes les heures pendant sept jours. Confirmé en retard, il active l'élève s'il
   reste une place. Sinon (offre complète, échéance déjà payée, inscription annulée), il passe à `UNALLOCATED` : le
   gérant le trouve avec `GET /sites/{siteId}/payments?status=UNALLOCATED`.

Il n'y a pas de remboursement. Signaler une absence prévient l'auto-école, sans annuler la séance ni changer les
minutes ; seul le gérant annule. Une séance annulée ne consomme rien ; une séance faite ou une absence constatée
consomme toute sa durée.

## État actuel

- Pas encore servi : cours théoriques et quiz, examens, avis, notifications, changement d'offre, reçus PDF,
  justificatifs d'agrément. Dans le contrat, ces opérations n'ont pas `x-implemented`.
- Les tests utilisent un faux Kernel. Restent à confirmer avec le vrai : le rattachement du créateur à son
  organisation, les statuts de paiement, le format de la notification et la lecture d'un fichier privé par le
  secrétaire.
- Redis, Kafka et Elasticsearch ont leurs propriétés, mais aucun code ne les utilise.

## Kernel

Services consommés :

```text
platform,payment,plan,ratings,dispute,addresses,file,actor,administration,roles,auth,cashier,accounting,material-stock,product,hrm,notification,resource,settings,organization,kyc
```

Renseigner les secrets réels dans l’environnement d’exécution, jamais dans Git.

## Production Yowyob

`docker-compose.yml` est réservé au développement local et peut lancer PostgreSQL. En production,
utiliser exclusivement `docker-compose.prod.yml`. Les choix effectifs sont consignés dans
`.yowyob/infrastructure.yaml` : `shared`, `dedicated`, `external` ou `disabled` indépendamment pour
PostgreSQL, Redis, Kafka, Elasticsearch et MinIO. Seuls les services marqués `dedicated` peuvent
être créés par ce Compose ; la CI refuse toute création non déclarée. Traefik reste partagé.

Le `.env` de production n'est jamais commité. Un DevOps le crée avec le playbook
`yowyob/deployment-platform/ansible/playbooks/provision-env.yml` à partir d'un Ansible Vault situé
hors du dépôt. Seul `.env.example`, sans secret, est versionné.
