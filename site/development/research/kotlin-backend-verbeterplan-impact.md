# Kotlin-backend: impact per verbetermaatregel (invoer voor grilling en spec)

Opvolger van [kotlin-backend-gebruik-en-verbeterkansen.md](./kotlin-backend-gebruik-en-verbeterkansen.md). Doel: per
maatregel omvang, risico en open vragen vastleggen, zodat `grilling` en daarna een spec ze kunnen toetsen.
Status: concept, nog niet gegrild.

## Meting van 2026-12-14

Schone build (`./gradlew compileKotlin compileTestKotlin --rerun-tasks --no-build-cache`, Gradle 9.8.0, Kotlin 2.4.21 (inmiddels 2.5.0 op main),
branch `chore/keycloak-basisimage-glibc-1109`): **11 compilerwaarschuwingen**, 6 in `src/main` en 4 in `src/test`; de
elfde staat in geen van beide (nog uit te zoeken). Soorten: 4× overbodige cast, 3× overbodige `!!`, 1× overbodige safe
call, 1× overbodige elvis, 1× `Duration.isPositive` overschaduwd door een member, 1× ongebruikte expressie.
Alle 11 zijn mechanisch op te lossen. Het log staat niet in de repo; de meting is herhaalbaar met bovenstaand commando.

Kanttekening: alleen de `compileKotlin`-taken zijn gemeten. Modules die een eigen compilerconfiguratie hebben, buildSrc en
`.kts`-scripts zijn niet apart bekeken.

## Maatregelen

| # | Maatregel | Omvang | Risico | Afhankelijk van |
|---|---|---|---|---|
| 1 | De 11 waarschuwingen oplossen | 11 plekken | Laag | Niets |
| 2 | `allWarningsAsErrors` aan in `backend/build.gradle.kts` (compilerOptions rond regel 175) | 1 regel plus #1 | Laag; breekt de build bij elke nieuwe waarschuwing, ook na een Kotlin-bump | #1 |
| 3 | `kotlin("stdlib-jdk8")` verwijderen | 13 `build.gradle.kts`-bestanden | Laag; sinds Kotlin 1.8 is de inhoud samengevoegd in `kotlin-stdlib` (JetBrains-changelog 1.8.0, bij uitvoering controleren) | Niets |
| 4 | Overbodige `!!` en onveilige casts in `src/main` opruimen (ca. 20 `!!`, 7 casts volgens het onderzoek) | Tientallen plekken in o.a. `TenantFileLoader`, `TenantModuleConfiguratie` | Laag tot midden; gedrag kan veranderen waar een NPE of ClassCastException nu als foutpad dient | Tests per plek |
| 4b | Casts op `Files.getAttribute(..., "unix:uid")` in `SleutelRechten.kt` | 6 plekken | Laag, maar platformgebonden en beveiligingsrelevant: eerst testdekking nagaan | |
| 5 | ArchUnit-regel `noNewCoroutineScopes` activeren (nu voorstel in `ProposedRules.kt:35`) | 1 regel | Laag als er nu geen overtredingen zijn; eerst draaien en tellen | |
| 6 | `-Xannotation-default-target` toevoegen | Vervalt | Niet nodig: sinds Kotlin 2.4 is `param-property` de standaard (zie "Uitkomst spike") | |
| 7 | Gradle 9.8.0 naar 9.9.4 | wrapper plus eventueel `verification-metadata.xml` | Laag | Niets |
| 8 | Kotlin 2.4.21 (inmiddels 2.5.0 op main) naar 2.5.0 | Al gedaan op `main` (`kotlinVersion=2.5.0`, Renovate) | Geen | |

Gevolgen voor de CI-poorten (AGENTS.md "Before you call it done"): `mise run build`, `test` en `lint` volstaan voor #1 t/m
#5. Raakt #4 `backend/core`, dan ook `backend:pitest-diff` en `backend:pitest-changed`. Een Gradle-bump (#7) kan
`mise run security:verify-dependencies` vragen.

## Bewust niet voorgesteld

Zie het onderzoek: de Keycloak-Java naar Kotlin, explicit API mode, MockK-migratie en volledig Reactor naar coroutines
leveren geen aantoonbare winst. detekt wacht op een stabiele versie voor Kotlin 2.x.

## Voorgestelde volgorde en snijding

1. Eén ticket: #1 + #2 + #3 (mechanisch, klein, één PR).
2. Eén ticket: #4 per module, met tests eerst (`tdd`); #4b apart vanwege beveiliging.
3. Eén ticket: #5 (regel eerst meten, dan activeren).
4. Eén spike: #6 op één module.
5. Losse upgrades #7 en later #8 via de bestaande dependency-updateworkflow.

## Vragen voor de grilling

- Moet `allWarningsAsErrors` ook voor testcode gelden, of alleen `src/main`?
- Willen we waarschuwingen ook in CI blokkeren, of alleen lokaal (Kotlin-bump zou dan de pipeline breken)?
- Is een `!!` ooit een bewust foutpad (bijvoorbeeld een startup-invariant) en hoort dan `requireNotNull` met melding?
- Welke van de 7 casts zijn aantoonbaar veilig (type komt uit een eigen bron) en welke komen van extern verkeer?
- Past #6 bij de Jackson- en Spring Security-annotaties die we gebruiken, of verandert het de plek van een annotatie?
- Hoort Kotlin 2.5 bij Spring Boot 4.2.0 gevalideerd te zijn voordat we bumpen?

## Niet geverifieerd

- De elfde waarschuwing en de oorsprong ervan.
- Of de cijfers voor `!!` en casts uit het eerste onderzoek (agentmeting) kloppen; mijn eigen grep daarop was te grof om te tellen.
- Dat `stdlib-jdk8` zonder effect is; de build bewijst het pas bij verwijderen.
- Versies "nieuwste stable": alleen uit zoekresultaten, niet bij spring.io of kotlinlang.org zelf bevestigd.

## Uitkomst spike `-Xannotation-default-target` (#1197)

**Besluit: de vlag niet toevoegen.** `main` staat op Kotlin 2.5.0 (`backend/gradle.properties`, `kotlinVersion`). Een proef met
`freeCompilerArgs.add("-Xannotation-default-target=param-property")` op `zgw:berichten` laat de compiler falen met
"The argument '-Xannotation-default-target=param-property' is redundant for the current language version 2.5", omdat
`allWarningsAsErrors` een overbodig argument fataal maakt. De proef is teruggedraaid.

Onderbouwing uit bronnen (niet bij kotlinlang.org zelf nagelezen, alleen via zoekresultaten):

- Kotlin 2.2 voerde de regel in als preview met de vlag; zonder vlag blijft de oude werking tot 2.3
  ([What's new in Kotlin 2.2.0](https://kotlinlang.org/docs/whatsnew22.html)).
- Vanaf Kotlin 2.4 is `param-property` de standaard; de Spring Initializr en de Spring Petclinic-Kotlin laten de vlag vanaf 2.4 weg
  ([Spring Petclinic Kotlin, PR 142](https://github.com/spring-petclinic/spring-petclinic-kotlin/pull/142)).
- De Spring Boot-documentatie (versie 4.1) beveelt de vlag aan om de toekomstige standaard te gebruiken
  ([Kotlin Support](https://docs.spring.io/spring-boot/4.1/reference/features/kotlin.html)); met Kotlin 2.4+ is die toekomst er.

Niet geverifieerd: of de Spring Boot 4.2-documentatie de vlag nog noemt, en of er in de repo constructor-properties met
annotaties staan waarvan het gedrag bij de overgang naar 2.4 is veranderd (Bean Validation op constructorparameters). Dat laatste
was met de standaardwijziging in 2.4 al van toepassing en valt niet onder deze spike.
