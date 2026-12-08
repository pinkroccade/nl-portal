#!/bin/sh
# Vervangt de plaatshouders in de runtime-configuratie door de omgevingsvariabelen (#900). De paden zijn
# overschrijfbaar zodat scripts/frontend-entrypoint.test.mjs het script buiten het image kan draaien.
set -eu

template="${CONFIG_TEMPLATE:-/usr/share/nginx/html/config.template.js}"
uitvoer="${CONFIG_OUT:-/tmp/config.js}"

echo "[NL Portal] Substituting configuration from env vars"

envsubst < "$template" > "$uitvoer"

# Zonder deze variabelen stuurt de browser geen verzoek naar een adres: het scherm blijft wit. De
# nginx-entrypoint stopt de container bij een exitcode anders dan nul, dus de fout wordt zichtbaar
# in de log in plaats van pas bij de burger.
if [ -z "${GRAPHQL_URI:-}" ]; then
  echo "[NL Portal] GRAPHQL_URI is leeg of niet gezet; zet deze omgevingsvariabele, de frontend kan niet zonder" >&2
  exit 1
fi
if [ -z "${REST_URI:-}" ]; then
  echo "[NL Portal] REST_URI is leeg of niet gezet; zet deze omgevingsvariabele, de frontend kan niet zonder" >&2
  exit 1
fi

echo "[NL Portal] Done replacing variables in config.js"
