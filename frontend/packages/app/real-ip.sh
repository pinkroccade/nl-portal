#!/bin/sh
# Vertrouwde proxy's voor het herkomst-IP (#812). Achter de ingress is het adres van de verbinding dat van de controller; de
# login-limiet van de backend zou dan één teller voor alle burgers houden. NL_PORTAL_FRONTEND_TRUSTED_PROXIES (komma-gescheiden IP's of
# CIDR-blokken van de ingress) maakt van elk adres een set_real_ip_from: komt een verzoek van zo'n adres, dan leest nginx de client uit
# X-Forwarded-For (van rechts naar links, het eerste onvertrouwde adres) en is $remote_addr die client. Leeg: geen proxy vertrouwd en
# telt het adres van de verbinding, zodat een client X-Forwarded-For nooit kan vervalsen.
set -eu

doelmap="${NGINX_CONF_DIR:-/etc/nginx/conf.d}"
bestand="$doelmap/00-real-ip.conf"
lijst="${NL_PORTAL_FRONTEND_TRUSTED_PROXIES:-}"

rm -f "$bestand"
[ -n "$lijst" ] || exit 0

regels=""
oud_ifs="$IFS"
IFS=','
for adres in $lijst; do
  adres=$(printf '%s' "$adres" | tr -d ' ')
  [ -n "$adres" ] || continue
  # Alleen letterlijke adressen en CIDR-blokken: een waarde met ; of een newline zou nginx-config injecteren.
  case "$adres" in
    *[!0-9a-fA-F:./]*) echo "[NL Portal] Ongeldig adres in NL_PORTAL_FRONTEND_TRUSTED_PROXIES: $adres" >&2; exit 1 ;;
  esac
  # Een prefix van alleen nullen (/0, /00) vertrouwt elk adres: dan zou een client zijn eigen X-Forwarded-For bepalen.
  case "$adres" in
    */*) [ -n "$(printf '%s' "${adres#*/}" | tr -d 0)" ] || { echo "[NL Portal] $adres vertrouwt elk adres; noem de adressen van de ingress" >&2; exit 1; } ;;
  esac
  regels="${regels}set_real_ip_from $adres;
"
done
IFS="$oud_ifs"
[ -n "$regels" ] || exit 0

{
  printf '%s' "$regels"
  echo "real_ip_header X-Forwarded-For;"
  echo "real_ip_recursive on;"
} > "$bestand"
echo "[NL Portal] Vertrouwde proxy's voor het herkomst-IP geschreven naar $bestand"
