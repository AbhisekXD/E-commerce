# Running on k3s

One server with at least 13 GB of usable memory (a 16 GB VPS). The design document says 8 GB, but that was
before Keycloak, Kafka, MinIO and the live service were added; `scripts/size.sh` refuses to size a smaller one.

## First time

1. Install k3s, set `vm.max_map_count=262144` (Elasticsearch needs it), open only ports 22, 80 and 443.
2. Point `*.example.com` at the server and install cert-manager.
3. Put your domain everywhere: `grep -rl example.com k8s | xargs sed -i 's/example\.com/your.domain/g'`.
   Set your own address in the `admin-only` middleware in `base/ingress.yaml`.
4. Set your image names and tag in `overlays/auto/kustomization.yaml` and `jobs/kustomization.yaml`. Build:
   - `docker build -t <registry>/shop-api:<tag> .`
   - `docker build -t <registry>/shop-realtime:<tag> shop-realtime`
   - `docker build -t <registry>/shop-web:<tag> -f web/Dockerfile --build-arg MEDIA_ORIGIN=https://media.your.domain .`
5. Secrets and settings, none of which are in Git:
   - `scripts/create-secrets.sh`
   - `node scripts/production-realm.mjs your.domain | kubectl -n shop create configmap keycloak-realm --from-file=shop-realm.json=/dev/stdin`
   - the secret `cloudflare-token` in `cert-manager`, and optionally `shop-payments` in `shop` for gateway keys
6. `kubectl apply -f k8s/cluster/`
7. `scripts/size.sh && kubectl apply -k k8s/overlays/auto`

Email verification is on in the production realm: set the SMTP server in Keycloak (Realm settings > Email) before
opening, or nobody can finish registering.

The API becomes ready only after the first migration, so continue with the release steps.

## Every release

    kubectl -n shop delete job shop-migrate minio-init --ignore-not-found
    kubectl apply -k k8s/jobs
    kubectl -n shop wait --for=condition=complete job/shop-migrate --timeout=10m
    kubectl apply -k k8s/overlays/auto
    kubectl -n shop rollout status deploy/shop-api deploy/shop-realtime deploy/shop-web

Migrations only add (expand, then contract in a later release), so `kubectl -n shop rollout undo deploy/shop-api`
is always possible.

## Adding a shop

Keycloak accepts a wildcard only at the end of a redirect address, so each shop's address
`https://<slug>.your.domain/*` must be added to the client `shop-web`. The slugs `auth`, `media` and `admin`
are taken by the platform.

## Backups

Nightly dumps go to the bucket `shop-backups` and are kept for 7 days. They are on the same disk as the shop:
copy the bucket to another provider (`mc mirror`) and rehearse a restore before going live.

## Load tests

`load/browse.js` and `load/flash-sale.js`, then `load/check.sql`. Run them against staging, not production:
they log in through the `shop-cli` client, like `scripts/kc-token.sh`, and the production realm does not have it.
