---
description: Stappen om in een testomgeving aan te tonen dat de beheerpoort, Redis en de andere cellen niet bereikbaar zijn langs de paden waar ze dicht horen te zijn.
---

# How-to: aantonen dat de beheerpoort niet via de ingress bereikbaar is

*Diátaxis: how-to.* Je toont aan dat de beheerpoort (8091), Redis en de andere cellen niet bereikbaar zijn langs de paden waar ze dicht horen te zijn.
De eisen staan in de [productietopologie](./referentie-productietopologie.md). Draai de stappen in een testomgeving die lijkt op productie en bewaar de uitvoer als bewijs per cel.

::: warning Niet op een cluster beproefd
Deze handleiding is geschreven uit de chart en de documentatie; ze is niet op een cluster doorlopen. Meld afwijkingen bij het team en pas de stappen aan.
:::

Vervang `<release>` door de releasenaam, `<ns>` door de namespace van de cel en `portaal.gemeente.nl` door een tenantdomein van de cel.

## 1. De beheerpoort staat niet in een Service of Ingress

```powershell
kubectl -n <ns> get svc,ingress,httproute -o yaml | Select-String "8091"
```

Verwacht: geen treffers. Een treffer betekent dat een Service, Ingress of route de beheerpoort publiceert.

## 2. Van buiten kom je er niet bij

Vanaf een machine buiten het cluster, via het publieke tenantdomein:

```powershell
curl.exe -sS -o NUL -w "%{http_code}\n" https://portaal.gemeente.nl/actuator/health
curl.exe -sS -m 5 -o NUL -w "%{http_code}\n" https://portaal.gemeente.nl:8091/actuator/health
```

Verwacht: de eerste geeft geen beheerantwoord. Op de applicatiepoort bestaat de actuator niet; je krijgt 401 of 404, nooit de health-payload ([ADR 0026](../../development/adr/0026-least-functionality-in-een-gedeelde-runtime.md), besluit 8).
De tweede time-out of weigert de verbinding.

## 3. Vanuit het cluster kom je er alleen bij als scraper

Start een wegwerp-pod in een namespace die niet de scraper is en probeer het pod-IP van de backend:

```powershell
$ip = kubectl -n <ns> get pod -l app.kubernetes.io/instance=<release>,app.kubernetes.io/component=backend -o jsonpath="{.items[0].status.podIP}"
kubectl run netcheck --rm -it --restart=Never --image=<testimage-met-curl> -n <andere-namespace> -- curl -sS -m 5 -o /dev/null -w "%{http_code}\n" "http://${ip}:8091/actuator/health"
```

Verwacht: time-out. Herhaal dit vanuit de namespace van de scraper: daar hoort de poort wel open te zijn. Een time-out vanuit de scraper betekent dat de policy te streng is; een antwoord vanuit een andere namespace betekent dat ze te ruim is of niet wordt afgedwongen.

## 4. De NetworkPolicy wordt afgedwongen

Controleer dat de CNI-plug-in policies uitvoert: stap 3 moet time-outen, ook voor een pod in dezelfde namespace die niet in de `from` staat. Time-out je niet, dan bestaan de policies alleen op papier.

## 5. Redis en cellen zijn gescheiden

- Redis van de cel is alleen bereikbaar vanuit de backend-pods van die cel: herhaal stap 3 naar het Redis-adres op poort 6379 vanuit een pod van een andere cel; verwacht een time-out.
- Elke cel wijst naar een eigen Redis-instantie: vergelijk `backend.redis.host` per release en bevestig dat ze verschillen (`helm get values <release> -n <ns>`).
- Een cel heeft alleen de geheimen van haar eigen tenants: controleer de secrets die in de namespace van de cel staan.

## 6. De cloud gateway scheidt per tenant

Dit kan de applicatie niet aantonen. Vraag de beheerder van de gateway om de configuratie per tenant en bevestig dat een cel alleen de mTLS-identiteit van haar eigen tenants gebruikt. Leg het antwoord vast; het blijft een open verificatie tot die bevestiging er is.

## Wat je vastlegt

Per cel: datum, release, de uitvoer van de stappen 1 tot en met 5 en de bevestiging van stap 6. Dat is het bewijs van bestaan en werking bij een audit ([BIO2-overzicht](../../development/research/multitenancy-bio-asvs-tenantscheiding.md#31-scheiding-van-gegevens-en-autorisatie)).
