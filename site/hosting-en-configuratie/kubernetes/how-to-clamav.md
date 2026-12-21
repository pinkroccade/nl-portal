---
description: Stappen om een ClamAV-scanner in het cluster te zetten, aan de backend te koppelen en de egress te openen, met manifesten en let-op-punten voor beschikbaarheid.
---

# How-to: ClamAV draaien in Kubernetes

*Diátaxis: how-to.* De chart levert geen ClamAV; ze zet alleen de verbinding in de configuratie van de backend. Deze how-to zet een scanner neer
en koppelt hem. Lokaal starten staat in [Lokaal draaien met Compose](../lokaal-draaien-met-compose.md#clamav-virusscan-lokaal).

## Wanneer heb je ClamAV nodig

De virusscan is verplicht voor een tenant met `modules.taak`, omgevingstype `acceptatie` of `productie` en de flag `permission.taak.enabled` aan:
de taakmodule is de enige die documenten uploadt. Zonder scanner weigert de backend dan te starten. Staat de taakflag voor een tenant uit,
of heeft de tenant geen `modules.taak`, dan is er geen eis. Zie [Wat het omgevingstype verplicht](../tenantbestand-flag-en-secret-store.md).

Eén scanner kan de hele cel bedienen. ClamAV bewaart niets per aanvraag en de backend scant voordat het document naar de Documenten API
van de betreffende gemeente gaat; de scanner is gedeelde infrastructuur van de cel, geen tenantgegeven.

## Stappen

1. **Deploy de scanner** met de manifesten hieronder. Pin de image op tag en digest (zoals `docker-compose/compose.yaml` doet) en laat Renovate hem bijwerken.
2. **Zet de verbinding** in de values van de backend:

   ```yaml
   backend:
     modules:
       clamav: {enabled: true, hostname: clamav.<namespace>.svc, port: 3310}
   ```

   De chart maakt hiervan `NLPORTAL_CONFIG_VIRUSSCAN_CLAMAV_ENABLED`, `..._PROPERTIES_HOSTNAME` en `..._PROPERTIES_PORT`; een ingeschakelde scanner zonder hostname weigert de install.
3. **Open de egress** van de backend naar de scanner op poort 3310 ([egress per module](./referentie-infra-vereisten.md#egress-per-module)).
4. **Controleer** de start: de backend logt `ClamAV virusscan is loaded with host: … and port: …`. Staat die regel er niet, dan staat `enabled` uit.

## Manifesten

Het voorbeeld is niet op elke omgeving getest. Controleer het gebruikers-id, de mountpaden en een read-only root-filesystem voor jouw image-tag.

```yaml
apiVersion: v1
kind: ConfigMap
metadata:
  name: clamav-config
data:
  clamd.conf: |
    # Een upload groter dan dit kapt clamd af: houd dit gelijk aan de maximale bestandsgrootte van de backend.
    StreamMaxLength 100M
    MaxThreads 20
---
apiVersion: apps/v1
kind: Deployment
metadata:
  name: clamav
spec:
  replicas: 2
  selector:
    matchLabels: {app: clamav}
  template:
    metadata:
      labels: {app: clamav}
    spec:
      automountServiceAccountToken: false
      securityContext:
        runAsNonRoot: true
        runAsUser: 100        # de clamav-gebruiker in de officiële image
        runAsGroup: 101
        seccompProfile: {type: RuntimeDefault}
      containers:
        - name: clamav
          image: clamav/clamav:<tag>@sha256:<digest>
          ports:
            - containerPort: 3310
          resources:
            requests: {cpu: 250m, memory: 1.5Gi}
            limits: {memory: 3Gi}      # clamd laadt de signature-database in het geheugen
          securityContext:
            allowPrivilegeEscalation: false
            capabilities: {drop: [ALL]}
          startupProbe:                # de eerste start haalt de database op en laadt hem
            exec: {command: ["/usr/local/bin/clamdcheck.sh"]}
            periodSeconds: 10
            failureThreshold: 30
          readinessProbe:
            exec: {command: ["/usr/local/bin/clamdcheck.sh"]}
            periodSeconds: 30
          volumeMounts:
            - {name: db, mountPath: /var/lib/clamav}
            - {name: run, mountPath: /run/clamav}
            - {name: tmp, mountPath: /tmp}
            - {name: config, mountPath: /etc/clamav/clamd.conf, subPath: clamd.conf}
      volumes:
        - {name: db, emptyDir: {}}       # elke pod haalt zelf de database op via freshclam
        - {name: run, emptyDir: {}}
        - {name: tmp, emptyDir: {}}
        - {name: config, configMap: {name: clamav-config}}
---
apiVersion: v1
kind: Service
metadata:
  name: clamav
spec:
  selector: {app: clamav}
  ports:
    - {port: 3310, targetPort: 3310}
---
apiVersion: networking.k8s.io/v1
kind: NetworkPolicy
metadata:
  name: clamav-alleen-backend
spec:
  podSelector:
    matchLabels: {app: clamav}
  policyTypes: [Ingress]
  ingress:
    - from:
        - podSelector:
            matchLabels: {app.kubernetes.io/name: nl-portal-backend}   # controleer het label van de backend-pods
      ports:
        - {port: 3310}
```

## Let op

- **Beschikbaarheid.** Valt de scanner uit, dan falen de uploads van alle tenants in de cel: het uploadendpoint faalt dicht met een 503 (`VIRUSSCAN_NIET_BESCHIKBAAR`). Draai daarom minstens twee replica's achter één Service.
- **Capaciteit.** `MaxThreads` (standaard 10) begrenst het aantal gelijktijdige scans. Dimensioneer daarop bij veel tenants.
- **Signature-updates.** Elke pod haalt de database zelf op bij `database.clamav.net`. Loopt uitgaand verkeer via een gateway, regel die doorgang of gebruik een interne mirror. Zonder verse database scant ClamAV met verouderde signatures.
- **Geheugen en opstarttijd.** Reken op ongeveer 1,5 tot 3 GiB per pod en een eerste start van enkele minuten, daarom de `startupProbe`.
- **Netwerk.** ClamAV praat platte TCP zonder TLS of authenticatie. Houd hem in het cel-netwerk en laat alleen de backend erbij, zoals de NetworkPolicy hierboven.
- **Readiness van de backend.** De health-indicator `clamav` is alleen DOWN als de scan aan staat én verplicht is en de scanner niet antwoordt; in elk ander geval is hij UP.
