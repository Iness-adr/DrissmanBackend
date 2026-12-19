#!/usr/bin/env bash
# Développement local : crée un rôle applicatif ORDINAIRE, propriétaire de sa base.
# Le compte créé par l'image est superutilisateur et contournerait l'isolation RLS.
set -Eeuo pipefail

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
  -v role="$APP_DB_USERNAME" -v pass="$APP_DB_PASSWORD" -v db="$APP_DB_NAME" <<'SQL'
CREATE ROLE :"role" LOGIN PASSWORD :'pass' NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
CREATE DATABASE :"db" OWNER :"role";
SQL
