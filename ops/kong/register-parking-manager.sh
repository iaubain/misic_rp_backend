#!/bin/bash
# -----------------------------------------------------------------------------
# Register (or re-register) ONLY the parking-manager service + route in Kong.
# Safe to rerun — 409 "already exists" is treated as success. If you need to
# force a fresh registration, see the DELETE snippet at the bottom.
#
# Usage:
#   sudo bash /opt/kong/register-parking-manager.sh
#
# Preconditions:
#   - Kong admin API reachable at $KONG_ADMIN (default http://localhost:20101)
#   - parking-manager container publishes 9099 on 0.0.0.0 (visible via the
#     docker bridge gateway 172.19.0.1)
#   - DNS for api-misic.galaxygroup.biz points at this box
# -----------------------------------------------------------------------------

set -u
ADMIN="${KONG_ADMIN:-http://localhost:20101}"
SERVICE_NAME="parking-manager-srv"
ROUTE_NAME="parking-manager-route"
UPSTREAM_HOST="172.19.0.1"
UPSTREAM_PORT="9099"
PUBLIC_HOST="api-misic.galaxygroup.biz"
ROUTE_PATH="/parkingManager"

post() {
  local path=$1; shift
  local resp code
  local args=()
  for kv in "$@"; do args+=(--data "$kv"); done
  resp=$(curl -sS -w '\n%{http_code}' -X POST "$ADMIN$path" "${args[@]}")
  code=${resp##*$'\n'}
  if   [[ $code == 2* ]]; then echo "  [${code}] POST $path"
  elif [[ $code == 409 ]]; then echo "  [${code}] POST $path (already exists, skipping)"
  else echo "  [${code}] POST $path  <-- FAILED"; echo "${resp%$'\n'*}" | sed 's/^/        /'; exit 1
  fi
}

echo "==== register service ===="
post /services \
     name="$SERVICE_NAME" \
     protocol=http \
     host="$UPSTREAM_HOST" \
     port="$UPSTREAM_PORT"

echo "==== register route ===="
post "/services/$SERVICE_NAME/routes" \
     name="$ROUTE_NAME" \
     "paths[]=$ROUTE_PATH" \
     "hosts[]=$PUBLIC_HOST" \
     'protocols[]=http' 'protocols[]=https' \
     strip_path=false \
     preserve_host=false

echo "==== verify ===="
curl -sS "$ADMIN/services/$SERVICE_NAME" | jq '{id, name, host, port, protocol}'
curl -sS "$ADMIN/services/$SERVICE_NAME/routes" | jq '.data[] | {name, paths, hosts, protocols, strip_path, preserve_host}'

echo "==== smoke ===="
printf '  via proxy HTTP  : %s\n' \
  "$(curl -sS -o /dev/null -w '%{http_code}' -H "Host: $PUBLIC_HOST" \
     http://localhost:8000$ROUTE_PATH/api/v1/payment/config)"
printf '  via proxy HTTPS : %s\n' \
  "$(curl -sSk -o /dev/null -w '%{http_code}' -H "Host: $PUBLIC_HOST" \
     https://localhost$ROUTE_PATH/api/v1/payment/config)"
printf '  via public URL  : %s  (requires DNS)\n' \
  "$(curl -sS -o /dev/null -w '%{http_code}' \
     https://$PUBLIC_HOST$ROUTE_PATH/api/v1/payment/config)"

# -----------------------------------------------------------------------------
# To force a fresh registration (e.g. after changing upstream host/port):
#
#   curl -sS -X DELETE  $ADMIN/routes/parking-manager-route
#   curl -sS -X DELETE  $ADMIN/services/parking-manager-srv
#   sudo bash /opt/kong/register-parking-manager.sh
# -----------------------------------------------------------------------------
