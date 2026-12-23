#!/usr/bin/env bash
# Regenerates the Postman collection from the running API's OpenAPI spec.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p target/postman
curl -fsS "${API_URL:-http://localhost:8080}/v3/api-docs" -o target/postman/openapi.json
npx --yes -p openapi-to-postmanv2@5 openapi2postmanv2 -s target/postman/openapi.json -o target/postman/generated.json -p \
  -O folderStrategy=Tags,requestParametersResolution=Example,includeAuthInfoInExample=false
node scripts/merge-postman.js target/postman/generated.json postman/overlay.json > target/postman/collection.json
mv target/postman/collection.json "postman/Shop API.postman_collection.json"
