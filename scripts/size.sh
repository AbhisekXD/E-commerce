#!/usr/bin/env bash
# Reads the cluster's memory and CPU and writes k8s/overlays/auto/sizing.env.
# Run it again after resizing the server or adding a node, then: kubectl apply -k k8s/overlays/auto
# To try other sizes without a cluster: TOTAL_MB=15872 TOTAL_CPU=8 scripts/size.sh --print
set -euo pipefail

cd "$(dirname "$0")/.."

if [[ -z "${TOTAL_MB:-}" || -z "${TOTAL_CPU:-}" ]]; then
  allocatable=$(kubectl get nodes -o jsonpath='{range .items[*]}{.status.allocatable.memory}{" "}{.status.allocatable.cpu}{"\n"}{end}')
  TOTAL_MB=$(awk '{ v = $1; n = v + 0
    if (v ~ /Ki$/) n /= 1024; else if (v ~ /Mi$/) n *= 1; else if (v ~ /Gi$/) n *= 1024; else n /= 1048576
    s += n } END { print int(s) }' <<< "$allocatable")
  TOTAL_CPU=$(awk '{ s += ($2 ~ /m$/) ? $2 / 1000 : $2 } END { print int(s) }' <<< "$allocatable")
fi

clamp() { local v=$1; (( v < $2 )) && v=$2; (( v > $3 )) && v=$3; echo "$v"; }

# Data stores grow with the machine, within bounds
PG_MB=$(clamp $(( TOTAL_MB * 12 / 100 )) 1024 16384)
MONGO_MB=$(clamp $(( TOTAL_MB * 8 / 100 )) 768 8192)
REDIS_MB=$(clamp $(( TOTAL_MB * 5 / 100 )) 512 4096)
ES_MB=$(clamp $(( TOTAL_MB * 15 / 100 )) 2048 31744)
# k3s and Traefik 1024, Keycloak 1024, Kafka 1024, MinIO 512, PgBouncer 128
FIXED_MB=3712

API_POD_MB=768
WEB_POD_MB=256
REALTIME_POD_MB=384
REALTIME_MAX=3

FREE_MB=$(( TOTAL_MB - PG_MB - MONGO_MB - REDIS_MB - ES_MB - FIXED_MB ))
BUDGET_MB=$(( FREE_MB * 90 / 100 )) # the rest is for the extra pod during a rollout
WEB_MAX=$(clamp $(( BUDGET_MB / 5 / WEB_POD_MB )) 2 6)
API_MAX=$(( (BUDGET_MB - WEB_MAX * WEB_POD_MB - REALTIME_MAX * REALTIME_POD_MB) / API_POD_MB ))
if (( API_MAX < 2 )); then
  echo "Not enough memory: ${TOTAL_MB} MB leaves no room for two API pods next to the data stores." >&2
  exit 1
fi

PG_POOL_SIZE=$(clamp $(( TOTAL_CPU * 4 )) 20 200)
# Beside the pool: 15 for Keycloak, 20 for migrations, backups and administration
PG_MAX_CONNECTIONS=$(( PG_POOL_SIZE + 35 ))

sizing() {
  cat <<EOF
API_MAX=$API_MAX
WEB_MAX=$WEB_MAX
REALTIME_MAX=$REALTIME_MAX
PG_MEMORY=${PG_MB}Mi
PG_SHARED_BUFFERS_MB=$(( PG_MB / 4 ))
PG_EFFECTIVE_CACHE_MB=$(( PG_MB * 3 / 4 ))
PG_POOL_SIZE=$PG_POOL_SIZE
PG_MAX_CONNECTIONS=$PG_MAX_CONNECTIONS
MONGO_MEMORY=${MONGO_MB}Mi
MONGO_CACHE_GB=$(LC_ALL=C awk -v mb="$MONGO_MB" 'BEGIN { printf "%.2f", mb * 0.5 / 1024 }')
REDIS_MEMORY=${REDIS_MB}Mi
REDIS_MAXMEMORY_MB=$(( REDIS_MB * 70 / 100 ))
ES_MEMORY=${ES_MB}Mi
ES_HEAP_MB=$(( ES_MB / 2 ))
EOF
}

if [[ "${1:-}" == "--print" ]]; then
  sizing
else
  sizing > k8s/overlays/auto/sizing.env
fi
echo "RAM ${TOTAL_MB} MB, CPU ${TOTAL_CPU} -> API pods 2..${API_MAX}, web 2..${WEB_MAX}, database pool ${PG_POOL_SIZE}" >&2
