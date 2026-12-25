#!/usr/bin/env bash
# Adds what later phases need to a realm that ALREADY exists: the LOAN_APPROVER role, the service
# accounts of Access Governance and Compliance, and the look of the sign-in pages. (A new realm gets them from sentinelbank-realm.json.)
# Safe to run more than once.
#
# Run from the project root, with Keycloak running:  bash infra/keycloak/upgrade-realm.sh
set -euo pipefail

secret() {
  local value
  value=$(grep "^$1=" .env | cut -d= -f2- | tr -d '\r')
  [ -n "$value" ] || { echo "Set $1 in .env first" >&2; exit 1; }
  echo "$value"
}
GOVERNANCE_SECRET=$(secret KEYCLOAK_GOVERNANCE_SECRET)
COMPLIANCE_SECRET=$(secret KEYCLOAK_COMPLIANCE_SECRET)
export GOVERNANCE_SECRET COMPLIANCE_SECRET
CONTAINER=${KEYCLOAK_CONTAINER:-sb-keycloak}

docker exec -i -e GOVERNANCE_SECRET -e COMPLIANCE_SECRET "$CONTAINER" bash -s <<'EOF'
set -euo pipefail
kc() { /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config; }
trap 'rm -f /tmp/kcadm.config' EXIT
kc config credentials --server http://localhost:8080 --realm master \
  --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD"

kc update realms/sentinelbank -s loginTheme=sentinelbank   # the look of the sign-in pages

kc get roles/LOAN_APPROVER -r sentinelbank > /dev/null 2>&1 || \
  kc create roles -r sentinelbank -s name=LOAN_APPROVER \
    -s 'description=Approves loan applications. Never the same person as the LOAN_OFFICER who created them'

# service_account <client id> <name> <secret> <permission>...
service_account() {
  local id=$1 name=$2 secret=$3 permissions=()
  shift 3
  for permission in "$@"; do permissions+=(--rolename "$permission"); done
  if ! kc get clients -r sentinelbank -q "clientId=$id" --fields clientId | grep -q "$id"; then
    kc create clients -r sentinelbank -s "clientId=$id" -s "name=$name" \
      -s publicClient=false -s "secret=$secret" -s serviceAccountsEnabled=true \
      -s standardFlowEnabled=false -s directAccessGrantsEnabled=false \
      -s 'defaultClientScopes=["basic","roles","kc-admin-api"]'   # Keycloak's admin API refuses tokens without kc-admin-api
  fi
  kc add-roles -r sentinelbank --uusername "service-account-$id" --cclientid realm-management "${permissions[@]}"
  echo "$name is ready"
}
service_account sentinel-governance 'Access Governance Service' "$GOVERNANCE_SECRET" view-users manage-users view-realm
service_account sentinel-compliance 'Compliance Service' "$COMPLIANCE_SECRET" view-users view-realm
EOF
