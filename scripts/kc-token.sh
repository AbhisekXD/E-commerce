#!/usr/bin/env bash
# Prints an access token for a test user. Works only where the shop-cli client exists (local, CI).
# Usage: TEST_USER_PASSWORD=... scripts/kc-token.sh customer-a@shop.test
set -euo pipefail
: "${TEST_USER_PASSWORD:?set TEST_USER_PASSWORD}"
curl -fsS "${KEYCLOAK_URL:-http://localhost:8180}/realms/shop/protocol/openid-connect/token" \
  --data-urlencode grant_type=password --data-urlencode client_id=shop-cli --data-urlencode scope=openid \
  --data-urlencode "username=$1" --data-urlencode "password@-" < <(printf %s "$TEST_USER_PASSWORD") \
  | node -pe 'JSON.parse(require("fs").readFileSync(0,"utf8")).access_token'
