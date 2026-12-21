---
description: Startpunt voor ops en beheerders die NL Portal installeren en inrichten, met de pagina's over configuratie, modules, flags, koppelingen en foutcodes.
---

# Hosting & configuratie

Voor ops en beheerders die NL Portal installeren en inrichten.

- [Opzetten NL Portal](./opzetten-nl-portal.md)
- [Deployment guide](./deployment-guide.md)
- [Deployen op Kubernetes met Helm](./kubernetes/index.md): tutorial, how-to's, referentie en uitleg voor de Helm-chart
- [Feature flags: referentie](./feature-flags.md)
- [Feature flags-referentie: afhankelijkheden](./feature-flags.md#afhankelijkheden-tussen-modules)
- [Modulereferentie](./modulereferentie.md): vereiste modules, koppelingen en moduleconfiguratie per module (gegenereerd)
- [Lokaal draaien met Compose](./lokaal-draaien-met-compose.md): netwerk, eigen API of mock aansluiten, modulestatus lokaal
- [Connectiviteit](./connectiviteit.md)
- [Beheerpoort: modulestatus](./beheer-modulestatus.md)
- [Runbook: van foutcode naar oorzaak en eerste actie](./runbook-modulegezondheid.md): wat een foutcode of status betekent, waar je hem ziet en wat je als eerste doet
- [Keycloak](./keycloak.md)
- [Document filtering](./document-filtering.md)
- [Tenantbestand, flag en secret store](./tenantbestand-flag-en-secret-store.md) — voorgesteld: waar je wat instelt bij een gedeelde runtime
- [Veldreferentie van het tenantbestand](./tenantbestand-referentie.md): alle configuratievelden met type, verplicht en omschrijving, gegenereerd uit de KDoc
- [Zaakbronnen per tenant](./tenantbestand-flag-en-secret-store.md#zaken-zaken): `modules.zaken` met meer dan één zaakbron, het breukpunt van `modules.zakenapi` en wat een ontbrekende bron betekent
