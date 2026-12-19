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
`permission × organisation × site`. L'organisation et le site viennent du jeton, jamais d'un en-tête du client.

Ces permissions doivent être déclarées dans le Kernel et attribuées aux rôles, sinon l'API répond 403
(ou 404 pour l'exécution d'une séance) :

| Permission | Rôle prévu | Donne accès à |
| --- | --- | --- |
| `drissman:lesson:read` | Gérant | planning et quotas du site |
| `drissman:lesson:plan` | Gérant | planifier, déplacer, annuler, chercher un créneau, lire les absences |
| `drissman:fleet:manage` | Gérant | véhicules et maintenances |
| `drissman:staff:manage` | Gérant | personnel, permis enseignés, plages, congés |
| `drissman:lesson:execute` | Moniteur | démarrer, clôturer, constater une absence (ses séances seulement) |

L'élève n'a besoin d'aucune permission : il accède à ses propres données.

## État actuel

- La table `enrollments` et les crédits de `quota_movements` sont lus par le planning mais doivent être remplis
  par le module Inscription, qui n'existe pas encore : sans lui, aucune séance ne peut être planifiée.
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
