---
description: Naslag van wat de chart aanmaakt, met de labels, poorten, Ingress-routing en Pod Security waar een base-chart op kan bouwen.
---

# Referentie: het contract met de base-chart

*Diátaxis: referentie.* Services, poorten, labels en routing waar een base-chart op kan bouwen.

## Wat de chart aanmaakt

| Resource | Wanneer |
|---|---|
| Deployment en Service `<release>-nl-portal-backend` | altijd |
| Deployment en Service `<release>-nl-portal-frontend` | altijd |
| ConfigMap `<release>-nl-portal-backend` (niet-geheime omgeving) en `...-frontend` | altijd |
| ConfigMap `<release>-nl-portal-tenants` (tenantbestanden) | als `tenancy.tenants` is gezet |
| ConfigMap `<release>-nl-portal-flags` (feature flags, flagd JSON) | als `backend.featureFlags` is gezet |
| ServiceAccount | `serviceAccount.create` |
| Ingress | `ingress.enabled` (standaard uit) |

De chart maakt **geen** Secret, NetworkPolicy, PodDisruptionBudget, HorizontalPodAutoscaler, ExternalSecret, ServiceMonitor of Argo CD-resource en bundelt
geen subcharts. Met `nameOverride` volgen de namen `<release>-<nameOverride>-<component>`; `fullnameOverride` geeft `<fullnameOverride>-backend` en `-frontend`. Bevat
de releasenaam al de chartnaam, dan wordt die niet herhaald (release `nl-portal` geeft `nl-portal-backend`).

## Labels

Elke resource draagt de recommended labels van Kubernetes en `helm.sh/chart`:

| Label | Waarde |
|---|---|
| `app.kubernetes.io/name` | `nl-portal` (of `nameOverride`) |
| `app.kubernetes.io/instance` | de releasenaam |
| `app.kubernetes.io/component` | `backend` of `frontend` |
| `app.kubernetes.io/version` | `appVersion` van de chart |
| `app.kubernetes.io/part-of` | `nl-portal` |
| `app.kubernetes.io/managed-by` | `Helm` |

De selector van pods en Services bestaat uit `name`, `instance` en `component` en verandert na de eerste installatie niet. Gebruik die drie in je
NetworkPolicy, PodDisruptionBudget en ServiceMonitor.

## Poorten, probes en de actuator

| Poort | In de container | In de Service |
|---|---|---|
| backend `http` 8080 | ja | ja (`backend.service.port`) |
| backend `management` 8091 (`backend.management.port`, `MANAGEMENT_SERVER_PORT`) | ja | **nooit** |
| frontend `http` 8081 | ja | ja (Service-poort 80) |

De probes gebruiken de health-groups op de managementpoort (`/actuator/health/liveness` en `/readiness`, plus een startup-probe). Publiceer de managementpoort nooit
via een Ingress; zie [Beheerpoort: modulestatus](../beheer-modulestatus.md). De frontend-nginx stuurt `/graphql`, `/api`, `/oauth2`, `/login` en `/logout` door naar de
backend-Service (`NL_PORTAL_BACKEND_UPSTREAM`, door de chart gezet).

## Ingress-routing

De Ingress staat standaard uit, zodat je base-chart de routing kan regelen. Zet je hem aan (`ingress.enabled`, met `ingress.hosts`), dan gaan per host `/graphql`, `/api`,
`/oauth2`, `/login` en `/logout` naar de backend-Service en al het andere naar de frontend-Service. `Host` wordt ongewijzigd doorgegeven: de tenant volgt daaruit.
Bouw je de routing zelf, doe dan hetzelfde. Zet in beide gevallen het adres of de CIDR van de Ingress in `backend.trustedProxies`: de chart weigert te renderen als de Ingress aanstaat
en de lijst leeg is. Zonder die lijst telt de backend voor de login-limiet het adres van de ingresscontroller en delen alle burgers van een tenant één teller (#795).

### Istio met Gateway API

Loopt het verkeer via een `Gateway` met `gatewayClassName: istio` en een `HTTPRoute` (zoals in de cellen van [ADR 0021](../../development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md)), dan geldt dezelfde regel: zet het adres van de Istio-gateway-pod (of het blok van de gatewaypods) in `backend.trustedProxies`. Drie punten wijken af van ingress-nginx:

- **Istio voegt toe, nginx overschrijft.** Een door de client meegestuurde `X-Forwarded-For` blijft bij Istio staan en de gateway zet het adres van de verbinding er rechts achter (`203.0.113.99,10.244.0.9`: eerst de vervalste waarde, dan het echte adres). De backend loopt de keten van rechts naar links en neemt het eerste niet-vertrouwde adres, dus een vervalste waarde links telt niet. Dat werkt alleen als `trustedProxies` precies de gateway noemt en niets daarvoor.
- **De gatewaypod is de vertrouwde proxy.** Istio maakt bij een `Gateway` zelf een Deployment en Service aan (`<naam>-istio`). Vertrouw het pod-IP of het podblok van die Deployment, niet het Service- of loadbalanceradres.
- **Staat er een loadbalancer of proxy vóór de gateway, dan telt die mee.** Zet dan `gatewayTopology.numTrustedProxies` (in `meshConfig` of via de pod-annotatie `proxy.istio.io/config`) op het aantal hops vóór de gateway, en bewaar het bron-IP met PROXY-protocol of `externalTrafficPolicy: Local`. Anders ziet de gateway het adres van de loadbalancer of van de node (SNAT) en deelt elke burger één teller. Dat geldt ook voor Cilium als CNI (standaard SNAT; DSR of een Envoy-hopinstelling is nodig om het bron-IP te houden). Deze combinaties zijn niet in CI getoetst; controleer ze met `mise run bff:ingress-limiet` op een eigen cluster of met een testverzoek in je omgeving.

**Verificatie.** `INGRESS_VARIANT=istio mise run bff:ingress-limiet` zet een kind-cluster op met Istio 1.32 (profiel `minimal`), Gateway API-CRD's en een `Gateway` met `HTTPRoute`, en bewijst met twee client-pods dat de backend twee herkomsten en twee tellers telt. De taak draait in CI als matrixvariant van de job `ingress-limiet`; zie [CI-toolchain](../../development/workflows/ci-toolchain.md#login-limiet-achter-een-echte-ingress). Niet getoetst: een loadbalancer vóór de gateway, `numTrustedProxies` boven 0 en Cilium.

### Verkeer via de frontend-nginx

Lopen `/graphql`, `/api`, `/oauth2`, `/login` of `/logout` door de frontend-nginx (de quickstart, of een uitrol zonder die paden op de Ingress), dan zit er een tweede hop tussen de burger en de backend. Twee dingen moeten kloppen, anders telt de login-limiet het adres van de ingress of van de nginx:

1. De nginx moet de ingress vertrouwen: `frontend.trustedProxies` (leeg volgt `backend.trustedProxies`) wordt `NL_PORTAL_FRONTEND_TRUSTED_PROXIES`, en `25-real-ip.sh` in het image maakt er `set_real_ip_from` van met `real_ip_header X-Forwarded-For` en `real_ip_recursive on`. De nginx stuurt dan het adres van de burger als enige `X-Forwarded-For` door; een door de client meegestuurde keten gaat nooit door. Leeg betekent: niemand vertrouwd, dus het adres van de verbinding.
2. De backend moet de nginx vertrouwen: zet het podnetwerk van de frontend in `backend.trustedProxies`, want de backend leest `X-Forwarded-For` alleen van zijn vertrouwde proxy's. Dat vertrouwen geldt ook voor `Forwarded` en `X-Forwarded-Host`; de nginx overschrijft ze, maar een andere pod in dat netwerk kan ze zelf zetten. Beperk het blok dus tot de frontend-pods als je netwerk dat toelaat.

Een leeg `frontend.trustedProxies` volgt `backend.trustedProxies`. Daardoor vertrouwt de frontend-nginx dezelfde adressen als de backend, en dat is alleen juist als de ingress daar de enige is. Zet bij twijfel een eigen
`frontend.trustedProxies` met alleen de ingress en beperk het verkeer naar de backend met een NetworkPolicy. De chart weigert hostnamen en te brede blokken (onder /8 voor IPv4, onder /16 voor IPv6) bij het renderen.
Is de terugval actief en bevat `backend.trustedProxies` een blok breder dan één adres (alles behalve een los adres, `/32` of `/128`), dan waarschuwt `NOTES.txt` bij `helm install` en `helm upgrade`; de waarschuwing laat de uitrol slagen. Zet dan een eigen `frontend.trustedProxies` met alleen de ingress, of beperk het verkeer met een NetworkPolicy.

**Verificatie.** De unit-taak (`mise run test`) toetst `real-ip.sh` en de config zonder nginx. Het gedrag met de echte nginx van het image (de versie uit de `FROM`-regel van `frontend/Dockerfile`) bewijst
`mise run frontend:nginx-real-ip-integratie` (vereist Docker): met een vertrouwde proxy ziet de server het adres van de burger, een meegestuurde keten telt niet, en zonder vertrouwde proxy is `X-Forwarded-For` niet te vervalsen.
Dat de backend-login-limiet het adres achter een echte ingress telt, toetst `mise run bff:ingress-limiet` voor ingress-nginx en Istio (zie hierboven); de keten met de frontend-nginx ertussen is daar niet in meegenomen.

## Herstarten bij wijziging

Pods herstarten bij een wijziging van de omgevings-ConfigMap, de tenantbestanden en de feature flags (checksum-annotaties) en bij een nieuwe `backend.secretVersion`.
De chart rendert deterministisch: geen `lookup`, `rand*`, `now` of hooks.

## Pod Security

Beide pods voldoen standaard aan Pod Security "restricted": `runAsNonRoot` met een numerieke uid (1001 en 101), `readOnlyRootFilesystem`,
`allowPrivilegeEscalation: false`, alle capabilities gedropt en `seccompProfile: RuntimeDefault`. Schrijfbare paden zijn emptyDirs: `/tmp` op beide, en
`/etc/nginx/conf.d` op de frontend (de gerenderde nginx-configuratie). Het ServiceAccount-token wordt niet gemount.
