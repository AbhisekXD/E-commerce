#!/usr/bin/env bash
# Creates the Secret "shop-secrets" with new random values. Nothing is printed or written to disk.
# Refuses to replace an existing one: the data stores keep the passwords they were first started with.
set -euo pipefail

ns=${1:-shop}
kubectl get namespace "$ns" > /dev/null 2>&1 || kubectl create namespace "$ns"
if kubectl -n "$ns" get secret shop-secrets > /dev/null 2>&1; then
  echo "shop-secrets already exists in $ns; left unchanged." >&2
  exit 1
fi

# Hex only, so the values are safe inside connection strings
random() { openssl rand -hex "${1:-24}"; }

{
  for name in DB_PASSWORD DB_APP_PASSWORD DB_PLATFORM_PASSWORD KEYCLOAK_DB_PASSWORD KEYCLOAK_ADMIN_PASSWORD \
    MONGO_PASSWORD REDIS_PASSWORD ELASTIC_PASSWORD MINIO_ROOT_PASSWORD S3_SECRET_KEY KEYCLOAK_CLIENT_SECRET \
    SHOP_ADMIN_CLIENT_SECRET INTERNAL_API_TOKEN AUTH_SECRET LIVE_TICKET_SECRET REVALIDATE_SECRET; do
    echo "$name=$(random 32)"
  done
  echo "MINIO_ROOT_USER=root-$(random 4)"
  echo "S3_ACCESS_KEY=shop-api-$(random 4)"
} | kubectl -n "$ns" create secret generic shop-secrets --from-env-file=/dev/stdin
