---
description: Stappen om een module voor een tenant aan te zetten via de flag, het tenantbestand en het Secret, uitgewerkt voor de module taak met de virusscan als voorbeeld.
---

# How-to: een module aanzetten

*Diátaxis: how-to.* Voorbeeld: de module `taak` (taken uit Open Object) voor een tenant.

Elke module staat standaard uit. Een module aanzetten bestaat uit drie dingen: de flag per tenant, de koppeling en modulegegevens in het tenantbestand, en
de geheimen in het Secret. De chart kent geen aan/uit-schakelaar per module meer en controleert de afhankelijkheden niet: de backend bewaakt die zelf.

1. **Zet de flag aan** voor de tenant: `permission.<module>.enabled` in `backend.featureFlags` (flagd-formaat, targeting op de OIN van de tenant), bijvoorbeeld
   `permission.taak.enabled`. Een module die een andere nodig heeft, werkt pas als ook die aan staat; zie de [feature flags-referentie: afhankelijkheden](../feature-flags.md#afhankelijkheden-tussen-modules).

2. **Vul de modulegegevens in** als de module ze in de chart wil: `backend.modules.clamav.hostname` voor de virusscan. Welke velden dat zijn, staat in de [values-referentie](./referentie-values.md); de chart weigert een
   ingeschakelde module met een ontbrekende verplichte waarde.

3. **Beschrijf de koppeling in het tenantbestand** (`koppelingen` en `modules`): de URL van de bron, het authenticatietype en de *naam* van het geheim. Zie
   [Tenantbestand, flag en secret store](../tenantbestand-flag-en-secret-store.md) en [Connectiviteit](../connectiviteit.md).

4. **Voeg het geheim toe** aan het Secret, bijvoorbeeld `NL_PORTAL_GEHEIMEN_<OIN>_OBJECTENAPI_TOKEN` (waarde `Token <token>`), en bij sommige modules een
   vaste key ([secret-keys](./referentie-secret-keys.md)). Zie [secrets via ESO](./how-to-secrets-eso.md).

5. **Open de egress** van de backend naar de bron ([egress per module](./referentie-infra-vereisten.md#egress-per-module)).

De standaard van `backend.featureFlags` is leeg, dus alle flags uit: na een upgrade verliest een tenant die een module gebruikt die module tot de flag aan staat. Feature flags lever je als YAML onder
`backend.featureFlags`; de chart maakt er het flagbestand van ([Feature flags](../feature-flags.md), [feature flags-referentie: afhankelijkheden](../feature-flags.md#afhankelijkheden-tussen-modules)).

Controleer daarna `GET /actuator/modulestatus` op de beheerpoort ([Beheerpoort: modulestatus](../beheer-modulestatus.md)), als je `backend.beheer` hebt aangezet.
