#!/bin/bash
# -----------------------------------------------------------------------------
# Restore the Kong services + routes we captured from the admin API dump before
# the /opt/kong postgres volume (`kong_kong_data`) got wiped on 2026-12-07.
#
# Idempotent-ish: Kong returns 409 if a service/route already exists. The script
# keeps going so you can rerun it to patch gaps without starting from scratch.
#
# Usage (on misicsrv03):
#   sudo bash /opt/kong/restore-routes.sh
# or copy it in place and run.
#
# This covers eight MISIC services we saw in the pre-wipe dump + our own
# parking-manager-srv. It does NOT restore:
#   - certificates (kong-side TLS entities; check /certificates after)
#   - plugins       (check /plugins after; the dump showed none but was partial)
#   - consumers / credentials (none seen in the dump)
# Chase those with whoever owns the services if they're needed.
# -----------------------------------------------------------------------------

set -u
ADMIN="${KONG_ADMIN:-http://localhost:20101}"

say() { printf '==== %s ====\n' "$*"; }
post() {
  # post <path> <key=val> [key=val...]
  local path=$1; shift
  local args=()
  for kv in "$@"; do args+=(--data "$kv"); done
  local resp
  resp=$(curl -sS -w '\n%{http_code}' -X POST "$ADMIN$path" "${args[@]}")
  local code=${resp##*$'\n'}
  if   [[ $code == 2* ]]; then echo "  [${code}] $path"
  elif [[ $code == 409 ]]; then echo "  [${code}] $path (already exists, skipping)"
  else echo "  [${code}] $path  <-- FAILED"; echo "${resp%$'\n'*}" | sed 's/^/        /'
  fi
}

say services
post /services  name=airtelpaymntmngr-srv    protocol=http host=172.19.0.1   port=8086
post /services  name=misic-finances-svc      protocol=http host=10.10.79.233 port=8066
post /services  name=misic-auth-svc          protocol=http host=197.243.18.7 port=80
post /services  name=misic-finance-svc       protocol=http host=10.10.79.233 port=8066
post /services  name=misic-operation-srv     protocol=http host=197.243.18.7 port=80
post /services  name=misic-back-srv          protocol=http host=172.19.0.1   port=8088
post /services  name=misic-authmn-srv        protocol=http host=172.19.0.1   port=8087
post /services  name=misics-finances-v2-svc  protocol=http host=10.10.79.233 port=8068
post /services  name=parking-manager-srv     protocol=http host=172.19.0.1   port=9099

say routes
# format: post <service-path> name=... paths[]=... hosts[]=... strip_path=... preserve_host=...
post /services/misic-finance-svc/routes \
     name=misic-finance-route \
     'paths[]=/' 'hosts[]=misic-finance.galaxygroup.biz' \
     strip_path=false preserve_host=false

post /services/misics-finances-v2-svc/routes \
     name=misics-finance-v2-default-route-url \
     'paths[]=/' 'hosts[]=misic-finances.galaxygroup.biz' \
     strip_path=false preserve_host=false

post /services/airtelpaymntmngr-srv/routes \
     name=airtelpaymntmngr-default-route-1 \
     'paths[]=/api/v1/airtelPaymentAgent' 'hosts[]=api-misic.galaxygroup.biz' \
     strip_path=false preserve_host=false

post /services/misic-finances-svc/routes \
     name=misic-finances-route \
     'paths[]=/financialReports/CommandHandler/fact' 'hosts[]=misic-finances.galaxygroup.biz' \
     strip_path=false preserve_host=false

post /services/misic-authmn-srv/routes \
     name=misic-authmn-srv-default-route-1 \
     'paths[]=/api/v1/authorization' 'hosts[]=api-misic.galaxygroup.biz' \
     strip_path=false preserve_host=false

post /services/misic-operation-srv/routes \
     name=misic-operation-route \
     'paths[]=/' 'hosts[]=misic-operations.galaxygroup.biz' \
     strip_path=false preserve_host=true

post /services/misic-auth-svc/routes \
     name=misic-auth-routes \
     'paths[]=/financialReports/CommandHandler/fact' 'hosts[]=misic-finance.galaxygroup.biz' \
     strip_path=false preserve_host=false

post /services/misic-back-srv/routes \
     name=misic-back-srv-default-route-1 \
     'paths[]=/' 'hosts[]=backoffice-misic.galaxygroup.biz' \
     strip_path=false preserve_host=false

# Our own route — gets both HTTP and HTTPS protocols, unlike the MISIC legacy
# routes which Kong defaults to http+https anyway. Explicit for clarity.
post /services/parking-manager-srv/routes \
     name=parking-manager-route \
     'paths[]=/parkingManager' 'hosts[]=api-misic.galaxygroup.biz' \
     'protocols[]=http' 'protocols[]=https' \
     strip_path=false preserve_host=false

say counts
printf '  services: %s\n' "$(curl -sS $ADMIN/services | jq '.data | length')"
printf '  routes:   %s\n' "$(curl -sS $ADMIN/routes   | jq '.data | length')"
printf '  certificates: %s  (restore manually if non-zero drift expected)\n' \
       "$(curl -sS $ADMIN/certificates | jq '.data | length')"
printf '  plugins:      %s\n' "$(curl -sS $ADMIN/plugins | jq '.data | length')"
printf '  consumers:    %s\n' "$(curl -sS $ADMIN/consumers | jq '.data | length')"

say smoke
printf '  parking-manager via proxy (HTTP):  %s\n' \
  "$(curl -sS -o /dev/null -w '%{http_code}' -H 'Host: api-misic.galaxygroup.biz' \
     http://localhost:8000/parkingManager/api/v1/payment/config)"
printf '  parking-manager via proxy (HTTPS): %s\n' \
  "$(curl -sSk -o /dev/null -w '%{http_code}' -H 'Host: api-misic.galaxygroup.biz' \
     https://localhost/parkingManager/api/v1/payment/config)"
