# 38. Configuratiereferentie uit KDoc met KSP, standaardwaarden uit de runtime

## Status

Geaccepteerd (2026-12-20, epic [#1354](https://github.com/pinkroccade/nl-portal/issues/1354), proef [#1355](https://github.com/pinkroccade/nl-portal/issues/1355)). Toelichting van de architect: het doel is dat zowel de documentatie als de referentie-API één bron van waarheid hebben voor standaardwaarden en configuratie-opties, zodat de documentatie niet uit de pas loopt met de opties in de codebase. Besluit 2 (alleen `heeftStandaard`) dekte dat doel voor standaardwaarden niet; [#1369](https://github.com/pinkroccade/nl-portal/issues/1369) vervangt het (2026-12-21): de standaardwaarde komt uit een runtime-instantie en staat als `standaard` in `referentie.json`.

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
2. **Standaardwaarden komen uit een runtime-instantie, KSP levert alleen `heeftStandaard`.** (Vervangt het eerdere besluit `alleen heeftStandaard`, #1369.) KSP geeft de expressie niet; de bronregel parsen breekt bij elke herformattering en blijft verworpen. De generator (`StandaardwaardeLezer` in de source set `tooling` van :app, dus niet in de runtime van core en niet in de bootJar) bouwt elke configuratieklasse via Kotlin-reflectie met alleen de verplichte velden en leest de waarde van elk veld met `heeftStandaard`. Die komt als optioneel veld `standaard` in `referentie.json` (versie 1, een toevoeging: lezers negeren onbekende velden), als `default` in `tenant.schema.json` en als kolom `Standaard` in de docstabel. Een standaard staat er alleen als ze betrouwbaar is; anders ontbreekt de sleutel en blijft `heeftStandaard: true` (de tabel zegt dan "ja, zie omschrijving"). Betrouwbaar betekent:
   - **Vorm:** tekst, getal, boolean, duur (ISO-8601, `PT15M`), enum (de spelling uit het tenantbestand, anders de naam), lijst of map daarvan. Een standaard die `null` is staat als `"standaard": null` (niet ingesteld; het schema krijgt dan geen `default`). Een object (de velden erin hebben hun eigen standaard) en alles anders: geen `standaard`.
   - **Onafhankelijk:** de klasse wordt twee keer gebouwd met verschillende dummywaarden voor de verplichte velden (`"a"` en `"bbb"`, `1` en `-7`, een lege en een gevulde lijst); een standaard die verschilt hangt van een ander veld af en ontbreekt. Een afleiding die voor beide dummywaarden gelijk uitvalt (bijvoorbeeld een vergelijking waarvan de uitkomst niet verandert) valt niet op; schrijf zo geen standaard.
   - **Geen tenantwaarde of geheim:** een `@NietErfbaar`-veld en een `GeheimVerwijzing` krijgen nooit een standaard. `scripts/referentie-publicatie.mjs` staat de sleutel `standaard` toe, maar weigert hem bij een verplicht of niet-erfbaar veld; de rest van de whitelist blijft.
   - **Bouwbaar:** een klasse die niet te bouwen is (bijvoorbeeld een `init`-controle op een dummywaarde) geeft geen standaarden.
   - **Beperking:** een standaard uit de omgeving (systeemeigenschap, klok) is niet te herkennen; gebruik die niet in een configuratieklasse. Een standaard die een andere laag toepast (`maxAantal ?: STANDAARD_MAX_AANTAL`) staat alleen in de KDoc. Dat laatste is een bekende beperking: bij `null` met een terugvalwaarde in de code (bijvoorbeeld `deadline` met `STANDAARD_DEADLINE`) toont de referentie "niet ingesteld" en noemt alleen de KDoc de terugval, dus het doel "één bron" is daar nog niet gehaald. Vervolgpunt: zo'n terugval als echte standaard in de klasse zetten (`val deadline: Duration = STANDAARD_DEADLINE`) zodat de lezer hem ziet.
   `ConfiguratieReferentieAppTest` en `backend:referentie-check` falen als een standaard in de code verandert zonder bijgewerkt `referentie.json`.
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
- #1369 voegt `standaard` toe aan `referentie.json`, `default` aan het schema en een kolom aan de docstabel; de KDoc hoeft de waarde niet meer te herhalen.
- De modulenaam (`modules.<naam>`) is een `const val` in de registratieklasse (`TenantModuleConfiguratie.naam`); KSP rekent die niet door. Besluit 6 legt vast hoe het pad aan de klasse wordt gekoppeld.
- Eén nieuwe buildtool (KSP) met vijf nieuwe verificatiegegevens; Renovate bumpt het plugin mee.
- De vorm van `referentie.json` blijft uitbreidbaar: een optioneel veld `standaard` per veld (besluit 2) en `spelling` per enumwaarde zijn toevoegingen; lezers negeren onbekende velden.
- De standaardwaarde staat nu op één plek: de code. Referentie, schema en docs volgen daaruit; de KDoc beschrijft de betekenis.
- Een ArchUnit-regel (`ConfiguratieReferentieRegels`, #1420) bewaakt besluit 6: geen productieklasse buiten de module zelf en de tooling van `:app` (pakket `nl.nlportal.app..`) gebruikt klassen uit `nl.nlportal.configuratiereferentie`. De regel ziet bytecode, geen Gradle-configuraties: een module die `:configuratie-referentie` als `implementation` declareert zonder een klasse te gebruiken, valt erbuiten. Gebruik de module daarom alleen via `ksp` (`gradle/configuratie-referentie.gradle.kts`).
