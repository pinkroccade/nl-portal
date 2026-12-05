#!/bin/sh
# Vertrouwde proxy's voor het herkomst-IP (#812). Achter de ingress is het adres van de verbinding dat van de controller; de
# login-limiet van de backend zou dan één teller voor alle burgers houden. NL_PORTAL_FRONTEND_TRUSTED_PROXIES (komma-gescheiden IP's of
# CIDR-blokken van de ingress) maakt van elk adres een set_real_ip_from: komt een verzoek van zo'n adres, dan leest nginx de client uit
# X-Forwarded-For (van rechts naar links, het eerste onvertrouwde adres) en is $remote_addr die client. Leeg: geen proxy vertrouwd en
# telt het adres van de verbinding, zodat een client X-Forwarded-For nooit kan vervalsen.
set -eu
# Geen globbing: een waarde als * of ?/ in de lijst blijft letterlijk en wordt door de controle hieronder geweigerd.
set -f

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
  # Te brede blokken vertrouwen vrijwel elk adres, en dan bepaalt een client zijn eigen X-Forwarded-For. De ondergrens is /8 voor IPv4 en /16 voor
  # IPv6: ruim genoeg voor een podnetwerk of ingress-subnet (10.0.0.0/8 is het grootste privéblok) en sluit de brede blokken (/0 tot /7, /0 tot /15) uit.
  case "$adres" in
    */*)
      prefix=$(printf '%s' "${adres#*/}" | sed 's/^0*//')
      prefix="${prefix:-0}"
      case "$prefix" in
        *[!0-9]*) echo "[NL Portal] Ongeldige prefix in $adres" >&2; exit 1 ;;
      esac
      case "$adres" in
        *:*) minimaal=16; maximaal=128 ;;
        *) minimaal=8; maximaal=32 ;;
      esac
      if [ "${#prefix}" -gt 3 ] || [ "$prefix" -lt "$minimaal" ] || [ "$prefix" -gt "$maximaal" ]; then
        echo "[NL Portal] $adres is te breed of ongeldig (prefix /$minimaal tot /$maximaal); noem de adressen van de ingress" >&2
        exit 1
      fi ;;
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
