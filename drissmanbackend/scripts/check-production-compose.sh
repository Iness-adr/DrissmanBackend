#!/usr/bin/env bash
set -Eeuo pipefail

PROJECT_DIR="${1:-.}"
COMPOSE_NAME="${2:-docker-compose.prod.yml}"
SERVICE_NAME="${3:-}"
CONTAINER_NAME="${4:-}"
COMPOSE_FILE="$PROJECT_DIR/$COMPOSE_NAME"

fail() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }

[[ -f "$COMPOSE_FILE" ]] || fail "missing $COMPOSE_FILE"
[[ -f "$PROJECT_DIR/.env.example" ]] || fail "missing $PROJECT_DIR/.env.example"
[[ -n "$SERVICE_NAME" ]] || fail "service name is required as argument 3"
[[ -n "$CONTAINER_NAME" ]] || fail "container name is required as argument 4"

export APP_IMAGE="contract-validation:sha-0000000"
export DB_NAME="${DB_NAME:-contract_validation}" DB_USERNAME="${DB_USERNAME:-contract_validation}" DB_PASSWORD="${DB_PASSWORD:-contract-validation}"
export REDIS_PASSWORD="${REDIS_PASSWORD:-contract-validation}" KAFKA_CLUSTER_ID="${KAFKA_CLUSTER_ID:-MkU3OEVBNTcwNTJENDM2Qk}"
export MINIO_ACCESS_KEY="${MINIO_ACCESS_KEY:-contract-validation}" MINIO_SECRET_KEY="${MINIO_SECRET_KEY:-contract-validation-secret}"
docker compose -f "$COMPOSE_FILE" config -q
CONFIG="$(docker compose -f "$COMPOSE_FILE" config)"
SERVICES="$(docker compose -f "$COMPOSE_FILE" config --services)"
IMAGES="$(docker compose -f "$COMPOSE_FILE" config --images)"
INFRA_MANIFEST="$PROJECT_DIR/.yowyob/infrastructure.yaml"

grep -q "^[[:space:]]*$SERVICE_NAME:" <<<"$CONFIG" || fail "service $SERVICE_NAME is absent"
grep -q "container_name: $CONTAINER_NAME" <<<"$CONFIG" || fail "container_name must be $CONTAINER_NAME"
grep -q 'restart:' <<<"$CONFIG" || fail "restart policy is missing"
grep -q 'healthcheck:' <<<"$CONFIG" || fail "healthcheck is mandatory"
grep -q 'contract-validation:sha-0000000' <<<"$CONFIG" || fail "image must consume APP_IMAGE"

infra_mode() { local capability="$1"; [[ -f "$INFRA_MANIFEST" ]] || { printf 'shared\n'; return; }; awk -v capability="$capability" '$1 == capability ":" { print $2; exit }' "$INFRA_MANIFEST"; }
require_dedicated() { local capability="$1" evidence="$2" mode; mode="$(infra_mode "$capability")"; [[ "$mode" == "dedicated" ]] || fail "$evidence requires $capability=dedicated (found ${mode:-missing})"; }
if [[ -f "$INFRA_MANIFEST" ]]; then
  for capability in postgresql redis kafka elasticsearch minio; do mode="$(infra_mode "$capability")"; [[ "$mode" =~ ^(shared|dedicated|external|disabled)$ ]] || fail "invalid mode for $capability: ${mode:-missing}"; done
fi
while IFS= read -r service; do case "$service" in
  postgres|postgresql|mysql|mariadb|mongodb|mongo) require_dedicated postgresql "service $service" ;;
  redis) require_dedicated redis "service redis" ;;
  kafka|zookeeper|rabbitmq|nats) require_dedicated kafka "service $service" ;;
  elasticsearch|opensearch) require_dedicated elasticsearch "service $service" ;;
  minio) require_dedicated minio "service minio" ;;
  traefik) fail "Traefik must remain platform-managed" ;;
esac; done <<<"$SERVICES"
while IFS= read -r image; do
  if grep -Eiq '(^|/)(postgres|mysql|mariadb|mongo)(:|@|$)' <<<"$image"; then require_dedicated postgresql "image $image"; fi
  if grep -Eiq '(^|/)redis(:|@|$)' <<<"$image"; then require_dedicated redis "image $image"; fi
  if grep -Eiq '(^|/)(zookeeper|rabbitmq|nats)(:|@|$)|(^|/)(apache/kafka|bitnami/kafka|confluentinc/cp-kafka)(:|@|$)' <<<"$image"; then require_dedicated kafka "image $image"; fi
  if grep -Eiq '(^|/)(elasticsearch|opensearchproject/opensearch)(:|@|$)' <<<"$image"; then require_dedicated elasticsearch "image $image"; fi
  if grep -Eiq '(^|/)minio/minio(:|@|$)' <<<"$image"; then require_dedicated minio "image $image"; fi
done <<<"$IMAGES"

grep -q '^networks:' <<<"$CONFIG" || fail "production Compose must declare the shared Docker network"
grep -q 'name: yowyob' <<<"$CONFIG" || fail "production Compose must use the yowyob network"
grep -q 'external: true' <<<"$CONFIG" || fail "the yowyob network must be external"

printf 'Contract OK: %s (%s -> %s)\n' "$COMPOSE_FILE" "$SERVICE_NAME" "$CONTAINER_NAME"
