---
description: Naslag van de zones, poorten en eisen per cel in productie, met de eisen aan Redis en de cloud gateway, een voorbeeld-NetworkPolicy en wat de chart wel en niet doet.
---

# Referentie: productietopologie per cel

*Diátaxis: referentie.* Welke zones en poorten een cel in productie hoort te hebben, welke eisen Redis en de cloud gateway per cel stellen en hoe je dat controleert.
De chart legt geen clusterbeleid op ([het contract](./referentie-contract.md)); dit is wat je base-chart moet regelen. Het besluit erachter staat in
[ADR 0037](../../development/adr/0037-assume-breach-binnen-een-cel.md): de **celgrens is de scheiding tussen tenants**, dus elke eis hieronder geldt **per cel**.

::: warning Niet getoetst op een cluster
Deze pagina is geschreven uit de chart, de ADR's en de documentatie. Niets is op een echt cluster gedraaid. De verificatiestappen staan in
[Aantonen dat de beheerpoort niet via de ingress bereikbaar is](./how-to-netwerkscheiding-verifieren.md); tot een beheerder ze heeft doorlopen is de topologie een eis en geen bewijs.
:::

## Zones en verkeer

| Zone | Bevat | Mag ontvangen van | Mag verzenden naar |
|---|---|---|---|
| Edge | Ingresscontroller of Gateway API-gateway, certificaat en host-allowlist per tenant | internet (443) | frontend en backend van de eigen cel, alleen de applicatiepoort |
| Cel | frontend (8081), backend (applicatiepoort 8080, beheerpoort 8091), Redis van de cel | edge en binnen de cel (zie poorten) | zie egress |
| Platform | Keycloak (publieke ID-broker), observability | backend van de cel | Keycloak: de bronnen van de IdP |
| Bronnen | Open Zaak, Open Object, OpenKlant, OpenProduct, Haal Centraal, ClamAV | backend, via de cloud gateway waar die mTLS per gemeente doet | n.v.t. |

## Poorten

| Component | Poort | Bereikbaar voor | Nooit voor |
|---|---|---|---|
| frontend | 8081 | edge | andere cellen |
| backend, applicatiepoort | 8080 | edge, frontend van dezelfde cel | andere cellen |
| backend, beheerpoort (`backend.management.port`) | 8091 | de scraper en de probes van het platform | edge, ingress, Service, andere cellen |
| Redis | 6379 (TLS) | backend-pods van de eigen cel | alles anders |

De beheerpoort staat niet in een Service of Ingress. Alleen kubelet (probes) en je monitoring bereiken hem, rechtstreeks op het pod-IP. De routeindeling volgt
[ADR 0026](../../development/adr/0026-least-functionality-in-een-gedeelde-runtime.md) (besluit 8): publiek, sessie en beheer, waarbij beheer alleen op de managementpoort bestaat.

## Eisen per cel

- **Redis.** Eén eigen Redis-instantie per cel, met één ACL-gebruiker voor die cel en TLS. Nooit gedeeld tussen cellen: de sessiesleutels van Spring Session
  staan onder één vaste naamruimte, dus een gedeelde instantie scheidt cellen niet. Zonder persistentie ([ADR 0017](../../development/adr/0017-vluchtige-state-toegestaan.md)); de chart dwingt dat niet af.
  Alleen de backend-pods van de cel bereiken Redis.
- **Cloud gateway.** De app gebruikt geen clientcertificaten ([ADR 0021](../../development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md)); de gateway beëindigt de mTLS naar de bron en doet dat per gemeente.
  De eis aan de gateway: de mTLS-identiteit en de routering zijn per tenant gescheiden, en een cel gebruikt nooit de gateway-configuratie of -sleutels van een andere cel. De chart en de app kunnen dit niet afdwingen.
- **Keycloak.** Eén gedeelde publieke ID-broker per omgeving met een realm per tenant; de backend bereikt hem op 443. Dit is gedeeld platform, geen celgrens; zie [Keycloak](../keycloak.md).
- **Geheimen.** Een cel krijgt alleen de geheimen en clientsleutels van haar eigen tenants ([ADR 0021](../../development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md)).
- **Egress.** Per module, zie [egress per module](./referentie-infra-vereisten.md#egress-per-module). Standaard dicht, open alleen wat de aangezette modules nodig hebben.

## Voorbeeld-NetworkPolicy

Een startpunt voor je base-chart. De chart bevat dit bewust niet; het besluit dat clusterbeleid bij de base-chart ligt blijft gelden. Pas namen, labels, namespaces en bestemmingen aan.
De selectie gebruikt de labels `app.kubernetes.io/instance` (de release) en `app.kubernetes.io/component` (`backend` of `frontend`) die de chart zet.
Vervang `<release>` door de releasenaam van de cel, `<ingress-namespace>` door de namespace van je ingresscontroller en `<monitoring-namespace>` door die van je scraper.

```yaml
# 1. Standaard dicht voor alle pods in de cel-namespace.
apiVersion: networking.k8s.io/v1
kind: NetworkPolicy
metadata:
  name: cel-standaard-dicht
spec:
  podSelector: {}
  policyTypes: [Ingress, Egress]
---
# 2. Backend: applicatiepoort van edge en frontend, beheerpoort alleen van de scraper.
apiVersion: networking.k8s.io/v1
kind: NetworkPolicy
metadata:
  name: backend-ingress
spec:
  podSelector:
    matchLabels:
      app.kubernetes.io/instance: <release>
      app.kubernetes.io/component: backend
  policyTypes: [Ingress]
  ingress:
    - from:
        - namespaceSelector:
            matchLabels: {kubernetes.io/metadata.name: <ingress-namespace>}
        - podSelector:
            matchLabels:
              app.kubernetes.io/instance: <release>
              app.kubernetes.io/component: frontend
      ports:
        - {port: 8080, protocol: TCP}
    - from:
        - namespaceSelector:
            matchLabels: {kubernetes.io/metadata.name: <monitoring-namespace>}
      ports:
        - {port: 8091, protocol: TCP}
---
# 3. Frontend: alleen van de edge.
apiVersion: networking.k8s.io/v1
kind: NetworkPolicy
metadata:
  name: frontend-ingress
spec:
  podSelector:
    matchLabels:
      app.kubernetes.io/instance: <release>
      app.kubernetes.io/component: frontend
  policyTypes: [Ingress]
  ingress:
    - from:
        - namespaceSelector:
            matchLabels: {kubernetes.io/metadata.name: <ingress-namespace>}
      ports:
        - {port: 8081, protocol: TCP}
---
# 4. Backend-egress: DNS, Redis van de cel, Keycloak en de bronnen (via de cloud gateway).
apiVersion: networking.k8s.io/v1
kind: NetworkPolicy
metadata:
  name: backend-egress
spec:
  podSelector:
    matchLabels:
      app.kubernetes.io/instance: <release>
      app.kubernetes.io/component: backend
  policyTypes: [Egress]
  egress:
    - to:
        - namespaceSelector:
            matchLabels: {kubernetes.io/metadata.name: kube-system}
      ports:
        - {port: 53, protocol: UDP}
        - {port: 53, protocol: TCP}
    - to:
        - podSelector:
            matchLabels: {app.kubernetes.io/name: redis, cel: <cel>}   # label van jouw Redis van deze cel
      ports:
        - {port: 6379, protocol: TCP}
    - to:
        - ipBlock: {cidr: <keycloak-en-gateway-adressen>}            # of namespaceSelector voor Keycloak en de gateway
      ports:
        - {port: 443, protocol: TCP}
---
# 5. Frontend-egress: DNS en de backend van de cel (applicatiepoort).
apiVersion: networking.k8s.io/v1
kind: NetworkPolicy
metadata:
  name: frontend-egress
spec:
  podSelector:
    matchLabels:
      app.kubernetes.io/instance: <release>
      app.kubernetes.io/component: frontend
  policyTypes: [Egress]
  egress:
    - to:
        - namespaceSelector:
            matchLabels: {kubernetes.io/metadata.name: kube-system}
      ports:
        - {port: 53, protocol: UDP}
        - {port: 53, protocol: TCP}
    - to:
        - podSelector:
            matchLabels:
              app.kubernetes.io/instance: <release>
              app.kubernetes.io/component: backend
      ports:
        - {port: 8080, protocol: TCP}
```

Een NetworkPolicy werkt alleen als de CNI-plug-in ze afdwingt. Controleer dat voor je cluster ([verificatie](./how-to-netwerkscheiding-verifieren.md)).
Bij ClamAV zie je een voorbeeld in [ClamAV aanzetten](./how-to-clamav.md).

## Wat de chart wel en niet doet

De chart zet de beheerpoort niet in een Service en geeft de Ingress alleen de applicatiepoort. Een Service of route die jij of een andere base-chart toevoegt, kan dat doorbreken;
daarom is de verificatie een eigen stap en geen aanname.
