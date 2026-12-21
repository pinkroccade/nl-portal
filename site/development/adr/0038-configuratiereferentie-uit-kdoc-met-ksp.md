# 38. Configuratiereferentie uit KDoc met KSP, zonder standaardwaarden

## Status

Geaccepteerd (2026-12-20, epic [#1354](https://github.com/pinkroccade/nl-portal/issues/1354), proef [#1355](https://github.com/pinkroccade/nl-portal/issues/1355)). Toelichting van de architect: het doel is dat zowel de documentatie als de referentie-API één bron van waarheid hebben voor standaardwaarden en configuratie-opties, zodat de documentatie niet uit de pas loopt met de opties in de codebase. Besluit 2 (geen standaardwaarden in `referentie.json`) dekt dat doel voor standaardwaarden nog niet: zie "Open punt" onder Gevolgen.

## Context

De betekenis van configuratievelden staat op twee plekken: als KDoc in de Kotlin-dataclasses en met de hand in de site. Epic #1354 maakt van de KDoc de enige bron, met `referentie.json` als tussenformaat voor het schema, de doc-tabel en een referentie-endpoint. Dat hangt af van wat KSP (Kotlin Symbol Processing) over een constructorveld teruggeeft. Een wegwerpprocessor op `AfvalConfiguratie`, `BrpConfiguratie` en `TenantBestand` (met `Thema`, `Sessie`, `TenantKoppeling`, enums) in de echte backend-build (Kotlin 2.5.0, Gradle 9.9, KSP 2.3.16) gaf dit:

- **KDoc boven een `val` in de primaire constructor** komt terug als `docString` van de `KSPropertyDeclaration` (via `getDeclaredProperties()`), niet van de `KSValueParameter` (die heeft geen `docString`). Ook de KDoc boven een enumwaarde en boven de klasse komt terug.
- **Standaardwaarde:** alleen `KSValueParameter.hasDefault` (ja/nee). De expressie (`null`, `emptyList()`, `STANDAARD_VELDEN`, `Sessie()`, `MAX_INACTIVITEIT`) levert KSP niet. Alleen via de bronregel van de `location` te lezen, en dat is onbetrouwbaar bij meerregelige expressies en zegt bij een verwijzing naar een constante niets.
- **Annotaties:** `@NietErfbaar` staat op de *parameter* (`@Target(VALUE_PARAMETER)`), niet op de property. De processor leest `parameter.annotations`.
- **Typen:** geneste klassen, `List<T>`, `Map<K, V>`, nullability en `java.time.Duration` komen als opgeloste `KSType` met type-argumenten binnen; een geneste klasse volg je via `type.declaration`. Enumwaarden zijn `ENUM_ENTRY`-declaraties met naam en KDoc.
- **Enumspelling:** de spelling in het tenantbestand (`"digid-machtigen"`, via `@get:JsonValue waarde`) is een constructorargument van de enumwaarde; KSP levert die niet. De naam (`DIGID_MACHTIGEN`) wel.
- **Binaire klassen hebben geen KDoc.** Een klasse uit een andere Gradle-module is voor KSP alleen een classfile zonder `docString`. De processor moet dus draaien in de module waar de klasse staat, en bij verwijzingen over modulegrenzen niet op de KDoc daar rekenen.
- **Build:** KSP 2.3.16 draait op Kotlin 2.5.0 (K2) en Gradle 9.9 zonder aanpassing; de processor en het plugin gebruiken `allWarningsAsErrors` zonder problemen. Een nieuw plugin en dependency vergen vijf nieuwe `verification-metadata.xml`-componenten (alle `com.google.devtools.ksp`: plugin-marker, gradle-plugin, `symbol-processing-api`, `-aa-embeddable`, `-common-deps`), dus `mise run security:verify-dependencies` en een commit van het resultaat.

## Besluit

1. **KDoc via KSP, geen annotatie.** De terugval `@Beschrijving("…")` is niet nodig. De stijl is: `/** … */` direct boven het constructorveld; `@property` in de klasse-KDoc telt niet (KSP levert dat als klassetekst, niet per veld).
2. **Standaardwaarden komen niet in `referentie.json`, alleen `heeftStandaard` (boolean).** `tenant.schema.json` krijgt dus geen `default`. Wie de waarde wil weten, schrijft haar in de KDoc van het veld (zoals `STANDAARD_VELDEN` en de sessieduren daar al staan). Alternatief dat we verwerpen: de bronregel parsen; dat breekt bij elke herformattering. Alternatief voor later, als de vraag blijft: de standaard uit een runtime-instantie lezen (een kleine test die de klasse met alleen de verplichte velden bouwt); dat is een apart besluit.
3. **Eén processor per module waar configuratieklassen staan**, die naar een eigen bestand schrijft; een samenvoegstap bouwt het gecommitte `referentie.json`. Reden: zie de binaire-klassenregel hierboven.
4. **Globale vorm van `referentie.json`** (versie 1):

   ```json
   {
     "versie": 1,
     "velden": [
       {
         "pad": "modules.brp.aanvullendeHeaders",
         "type": { "soort": "map", "sleutel": "string", "waarde": "string" },
         "verplicht": false,
         "heeftStandaard": true,
         "nietErfbaar": true,
         "omschrijving": "Vaste headers voor elke aanroep naar de bron …"
       }
     ],
     "enums": [
       { "naam": "Inlogmiddel", "waarden": [ { "naam": "DIGID_MACHTIGEN", "omschrijving": null, "spelling": "digid-machtigen" } ] }
     ]
   }
   ```

   Een vlakke lijst per pad vanaf de tenantwortel (`modules.<naam>.<veld>`, `thema.footer.privacy`; een map of lijst krijgt `*` als sleutelsegment voor zijn element, bijvoorbeeld `koppelingen.*.url`; zie besluit 6), `type.soort` is `string|getal|boolean|duur|object|lijst|map|enum`, met `enum` verwijzend naar `enums`. Velden en enums staan gesorteerd, zodat de diff stabiel is. Geen tenantwaarden, alleen metadata.
5. **De enumspelling komt niet uit KSP, maar uit de runtime.** KSP levert het constructorargument van een enumwaarde niet. De samenvoegstap vult daarom per enumwaarde het optionele veld `spelling` aan uit `TenantbestandWaarde.waarde` (alleen voor enums die dat interface implementeren; voor een andere enum ontbreekt het veld). Dit breidt de vorm van besluit 4 uit; een lezer moet een ontbrekende `spelling` aankunnen (bijvoorbeeld `DocumentStatus.GEEN_STATUS`). Een annotatie `@Spelling` is niet nodig.
6. **Het pad `modules.<naam>` en de samenvoeging komen uit de runtime.** De naam is een `const val` in de registratieklasse en KSP rekent die niet door. De processor schrijft per module alleen klassen en velden; de samenvoegstap (`ConfiguratieReferentieGenerator`, build-tooling in de source set `tooling` van `:app`) koppelt elke configuratieklasse aan `TenantModuleConfiguratie.naam` via dezelfde ServiceLoader als de schema-generator. De processor vindt de beginklassen via `TenantModuleConfiguratie<T>` in de bron van de module en, voor core, via de KSP-optie `referentie.wortels`. Een element van een lijst krijgt net als een mapelement `*` in het pad. De processoruitvoer blijft in de build-map van de module en gaat niet in de jar: de tooling is geen onderdeel van de applicatie.

## Gevolgen

- #1357 (processor) bouwt op `docString` van de property, `hasDefault` en `parameter.annotations`; de build faalt bij een veld zonder KDoc (de faalregel staat centraal aan sinds #1360).
- #1358 en #1359 hoeven geen `default` te verwachten; #1362 (doc-tabel) toont "heeft standaard: ja/nee" en laat de waarde uit de tabel, tenzij die in de KDoc staat.
- De modulenaam (`modules.<naam>`) is een `const val` in de registratieklasse (`TenantModuleConfiguratie.naam`); KSP rekent die niet door. Besluit 6 legt vast hoe het pad aan de klasse wordt gekoppeld.
- Eén nieuwe buildtool (KSP) met vijf nieuwe verificatiegegevens; Renovate bumpt het plugin mee.
- De vorm van `referentie.json` blijft uitbreidbaar: een optioneel veld `standaard` per veld (open punt hieronder) en `spelling` per enumwaarde zijn toevoegingen; lezers negeren onbekende velden.
- **Open punt (standaardwaarden):** het doel is één bron voor opties én standaardwaarden. Met alleen `heeftStandaard` plus een waarde in de KDoc staat de standaard nog op twee plekken (code en KDoc). Het in besluit 2 genoemde alternatief, de standaard uit een runtime-instantie lezen (een test die de klasse met alleen de verplichte velden bouwt), is de route naar één bron en wordt vervolg-ticket [#1369](https://github.com/pinkroccade/nl-portal/issues/1369); tot dan geldt besluit 2.
