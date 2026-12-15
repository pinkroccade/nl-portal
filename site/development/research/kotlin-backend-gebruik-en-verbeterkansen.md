# Kotlin in de backend: omvang, kwaliteit van het gebruik en verbeterkansen

Onderzoek op verzoek van de opdrachtgever (Jarich Ypma), 2026-12-14. Vraag: in hoeverre is de codebase Kotlin, is dat
slim gedaan, en welke wijzigingen maken de backend consistenter, stabieler, sneller en veiliger? Bronnen: de repo op
`main` (commit `0506bbb2f`, branch `chore/keycloak-basisimage-glibc-1109`) en de primaire documentatie die per claim
met URL is genoemd. Er is niets gebouwd en geen test gedraaid: alle repo-cijfers komen uit `git ls-files`, `git grep`
en `wc`. Paden zijn relatief aan de repo-root; regelnummers zijn die van de genoemde commit.

## TL;DR

- De backend is voor 100% Kotlin; de enige Java staat buiten de Spring-backend: 9 bestanden (1.647 regels, 2,2% van
  alle JVM-/Gradle-code) in de Keycloak-provider `keycloak/provider/`, en dat is bewust Java.
- Het is grotendeels slim gedaan: Kotlin 2.4.21 (K2), kotlin-spring/allopen, `-Xjsr305=strict`, Gradle Kotlin DSL,
  ktlint via Spotless, ArchUnit, Sonar, pitest, geen `runBlocking` in productiecode, ~20 `!!` op ~27.600 regels main.
- Zwakke punten zijn klein en concreet: geen `allWarningsAsErrors`, het door Spring Boot aanbevolen
  `-Xannotation-default-target` ontbreekt, 13 overbodige `stdlib-jdk8`-regels, 7 onveilige casts in
  tenant-configuratie, en een voorgestelde maar niet-actieve ArchUnit-regel voor coroutine-scopes.
- Prestatiewinst door Java-naar-Kotlin of coroutines-i.p.v.-Reactor is niet te onderbouwen (geen bewijs gevonden);
  de winst zit in stabiliteit en consistentie, niet in snelheid.
- Zinvol: warnings meten en dan strenger maken, `stdlib-jdk8` weg, `!!` en casts opruimen, de coroutine-scope-regel
  activeren. Niet zinvol: Java naar Kotlin in Keycloak, explicit API mode, MockK-migratie, volledige Reactor-naar-
  coroutines-migratie, detekt nu (alleen alpha voor Kotlin 2.4).

## 1. Feiten: hoeveel Kotlin en Java

### Meetmethode (herhaalbaar)

Vanuit de repo-root, alleen door git gevolgde bestanden (dus `build/`, `node_modules` en gegenereerde output vallen
buiten de telling; er is geen gegenereerde Kotlin of Java in git gevonden):

```shell
git ls-files '*.java' '*.kt' '*.kts' '*.gradle' | sed -E 's/.*\.//' | sort | uniq -c            # bestanden per type
git ls-files 'backend/*.kt' | xargs wc -l                                                      # regels per bestand
# per module: tweede padcomponent (bij backend/zgw de derde); main = /src/main/, fixtures = /src/testFixtures/, rest = test
git ls-files 'keycloak/*' | grep -E '\.java$' | xargs wc -l                                    # Java
```

Regels zijn ruwe regels (inclusief lege regels, commentaar en de licentiekop van circa 15 regels per bestand; die kop
is niet apart afgetrokken). Een ruwe tool dus: gebruik de verhoudingen, niet de absolute getallen.

### Resultaat

| Taal / soort | Bestanden | Regels | Aandeel van JVM- en Gradle-code |
|---|---|---|---|
| Kotlin (`.kt`), `backend/` | 780 | 71.846 | 95,4% |
| Kotlin-script (`.kts`, Gradle), `backend/` | 30 | 1.813 | 2,4% |
| Java (`.java`), alleen `keycloak/provider/` | 9 | 1.647 | 2,2% |
| Groovy (`.gradle`), `backend/gradle/` | 2 | 45 | 0,06% |
| Java of Groovy in de Spring-backend | 0 | 0 | 0% |

Kotlin gesplitst: main 27.628 regels, test 43.718 regels, testFixtures 500 regels (alles in `core`). In `main` zitten
ook `buildSrc` (115) en de testmodules `bff-authentication-test` (30) en `portal-authentication-test` (212). Verhouding
test:main is ongeveer 1,6:1; de ArchUnit-module `architecture-test` is alleen test (6.185 regels, 102 bestanden).

| Module (zie `backend/settings.gradle.kts`) | main | test |
|---|---|---|
| `core` | 6.356 | 8.971 |
| `bff-authentication` | 3.678 | 5.052 |
| `zgw/openproduct` | 4.693 | 3.352 |
| `zgw/openklant` | 2.368 | 2.426 |
| `zgw/zaken-api` | 1.982 | 1.624 |
| `haalcentraal-brp` | 1.168 | 1.298 |
| `zgw/taak` | 1.182 | 2.065 |
| `zgw/documenten-api` | 1.049 | 1.183 |
| `payment-direct` | 895 | 1.785 |
| `architecture-test` | 0 | 6.185 |
| overige modules | zie meting | zie meting |

Alle Java zit in `keycloak/provider/src/{main,test}/java/nl/nlportal/keycloak/` (5 main-bestanden, 596 regels; 4
testbestanden, 1.051 regels). Het is een Keycloak-SPI-plugin (identity-provider-mappers, `SessionNoteMapper.java`,
`OidcClaimToSessionNoteMapper.java`, enz.) met een eigen Gradle-build (`keycloak/provider/build.gradle.kts:17-19, 60-64`:
plugin `java`, `options.release = 21`, `-Xlint:all -Werror`). Dat Java-target (21) is lager dan de backend-toolchain
(`backend/gradle.properties`: `javaVersion=25`) omdat het in het Keycloak-image draait.

Context, niet verder uitgewerkt: frontend `frontend/` bevat ongeveer 27.800 regels TypeScript (`.ts` en `.tsx`, zelfde
meetmethode), plus `.mjs`-scripts (131 bestanden in de hele repo).

## 2. Hoe Kotlin nu wordt gebruikt

### Build en compiler

| Onderdeel | Stand | Bewijs |
|---|---|---|
| Kotlin-versie | 2.4.21 (K2; K1 is vanaf 2.4 niet meer ondersteund) | `backend/gradle.properties` (`kotlinVersion`) |
| Spring Boot | 4.2.0 | `backend/gradle.properties` (`springBootVersion`) |
| Java-toolchain | 25 | `backend/gradle.properties` (`javaVersion`); `backend/build.gradle.kts:134-138` |
| Plugins | `kotlin-spring`, `allopen` voor alle subprojecten; `kotlin-jpa` niet nodig (geen database, ADR 0013) | `backend/build.gradle.kts:169-172`; `site/development/adr/0013-stateless-backend-zonder-database.md` |
| Compilerflags | alleen `-Xjsr305=strict` en `-Xemit-jvm-type-annotations` | `backend/build.gradle.kts:175-178` |
| `allWarningsAsErrors` / `extraWarnings` / `progressiveMode` | niet gezet | idem; zoekopdracht `git grep allWarningsAsErrors` levert niets |
| Explicit API mode | niet gezet | geen `explicitApi` in `*.kts` |
| `jvmTarget` | niet expliciet gezet (volgt de toolchain; de precieze afleiding is niet geverifieerd) | `backend/build.gradle.kts` |
| Gradle-DSL | Kotlin DSL voor 30 `.kts`; 2 Groovy-bestanden van samen 45 regels | `backend/gradle/build.gradle`, `backend/gradle/license-report/build.gradle` |
| Formattering | ktlint via Spotless 8.12.0; enkele regels uitgezet (wildcard imports, property-naming, max-line-length, import-ordering, package-name) | `backend/build.gradle.kts:92-130`; `backend/.editorconfig` (`[{*.kt,*.kts}]`) |
| Statische analyse | geen detekt; wel Sonar (`mise run backend:sonar`) en ArchUnit | `mise.toml:83-87`; `git grep -i detekt` levert niets |
| Mutatietests | pitest, alleen `nl.nlportal.core.*` met drempel (standaard 20, CI hoger) | `backend/core/build.gradle.kts:84-108` |
| Oud: `kotlin("stdlib-jdk8")` | in 13 build-bestanden, bijvoorbeeld `backend/core/build.gradle.kts:32` | `git grep '"stdlib' -- 'backend/*.kts'` |

De Java-compiler van de Keycloak-provider is juist strenger: `-Xlint:all -Werror` (`keycloak/provider/build.gradle.kts:63`).
De Kotlin-kant heeft dus minder compilerstrengheid dan het kleine Java-deel.

### Stack: WebFlux, coroutines en Reactor

De backend is reactief: `core/build.gradle.kts:37` `api(Dependencies.springWebFlux)`, `:38` WebClient,
`:46` `kotlinx-coroutines-reactor`, plus resilience4j-reactor (`:50`) en `context-propagation` (`:45`). Er is geen Spring MVC.
De gelaagdheid is gemengd en bewust verdeeld:

- Services en clients schrijven vooral `suspend fun`: 331 in `main`, 14 in tests.
- Reactor-typen (`Mono<`/`Flux<`) staan vooral in filters en infrastructuur: 87 regels in `main` in 21 bestanden, zoals
  `core/.../tenancy/TenantWebFilter.kt:59` (`contextWrite`), `core/.../koppeling/KoppelingClient.kt` en
  `bff-authentication/.../BffFilters.kt`.
- De tenant reist in de Reactor Context (`TenantWebFilter.kt:28, 59`); `ProposedRules.kt:35` legt vast waarom
  `runBlocking`/`GlobalScope`/`CoroutineScope(...)` niet mogen: de tenant valt dan uit de context. Productiecode bevat
  geen `runBlocking` en geen `GlobalScope` (`git grep`: 0 in `src/main`). Maar de regel staat alleen als voorstel:
  `architecture-test/.../ProposedRules.kt:35` en geen methode `noNewCoroutineScopes` in `ArchitectureRules` of
  `HttpClientRules`, dus niets dwingt het af.

### Signalen (`git grep`, regels, main incl. testFixtures / test)

| Signaal | main | test | Opmerking |
|---|---|---|---|
| `!!` (echte uitroeptekens) | 20 | 2 | main: o.a. `core/.../tenancy/TenantSchema.kt:78,81,135,141`, `zgw/openklant/.../OpenKlant2Service.kt:71,127,132,236`, `zgw/openproduct/.../OpenProductService.kt:838,940,959,1001`, `zgw/zaken-api/.../ZakenApiService.kt:238`, `graphql/.../GraphqlAutoConfiguration.kt:34`; één commentaarregel (`OpenProductDmnService.kt:110`) vermeldt dat een `!!` al is opgeruimd na Sonar-regel S6611 |
| `lateinit` | 0 | 132 | alleen tests |
| `@Suppress("UNCHECKED_CAST")` | 7 | 4 | main: `core/.../tenancy/TenantFileLoader.kt:116,139,554`, `TenantModuleConfiguratie.kt:81,95`, `zgw/openproduct/.../OpenProductService.kt:82` (op klasse), `zgw/zaken-api/.../AuthenticationFilter.kt:21` |
| `as?` / harde `as`-cast | 33 / 21 | 10 / 52 | |
| `: Any`, `<Any>`, `Any?` | 93 | 34 | niet nader beoordeeld |
| `catch (e: Exception)` | 7 | 0 | o.a. `bff-authentication/.../JwkSetBron.kt:100`, `core/.../koppeling/ClientAssertion.kt:73`, `zgw/zaken-api/.../ZakenApiService.kt:192` |
| `runBlocking` | 0 | 81 | tests |
| `.block(` | 0 | 148 | tests |
| `GlobalScope` | 0 | 0 | alleen in ArchUnit-regelteksten |
| `sealed class/interface` | 6 | 1 | 6 bestanden, o.a. `portal-authentication/.../Identiteit.kt`, `bff-authentication/.../Inlogbeslisser.kt` |
| `data class` | 247 | 41 | |
| `var` / `val` | 97 / 2.632 | 198 / 3.102 | sterk immutable |
| `else ->` in `when` | 40 | niet geteld | exhaustiviteit niet per `when` beoordeeld |
| `TODO(` / `FIXME` | 0 | 0 | |
| `@Deprecated` | 0 | 0 | |
| `inline fun` | 30 | 1 | `CODING_STANDARDS.md` (sectie Kotlin) beperkt publieke inline om Jacoco-dekking |
| `@JvmStatic/@JvmField/@JvmOverloads/@Throws` | 6 | 83 | Java-interop is beperkt |
| `TODO`-schuld, `@file:Suppress` | 0 | 0 | |

Test-stack: JUnit Jupiter (128 imports), AssertJ (182), Mockito-Kotlin (97 imports van `org.mockito.kotlin`, plus
`org.mockito.*`), kotlin.test-assert (4). Geen MockK en geen Kotest (`git grep` op imports: 0). Serialisatie:
`jackson-module-kotlin` (Jackson 3, `tools.jackson.module`) via `core/build.gradle.kts:44`, versie gepind op 3.3.0
(`backend/buildSrc/src/main/kotlin/Versions.kt:37`). ArchUnit: 102 bestanden onder `backend/architecture-test/` (laag-,
module-, tenancy-, HTTP-client-, faal- en authenticatieregels), maar geen Kotlin-specifieke regels, behalve de nog niet actieve
coroutine-scope-regel.

### Oordeel: is het slim gedaan?

Sterk:

1. 100% Kotlin in de Spring-backend, zonder Java-interop-vervuiling (6 `@Jvm*` in main).
2. Moderne toolchain: Kotlin 2.4.21 is de nieuwste 2.4-patch (kotlinlang.org-releasepagina noemt 2.4.21 op 2026-10-08;
   zie bronnen), K2-only, Java 25-toolchain.
3. Immutability en null-safety in de praktijk: 2.632 `val` tegen 97 `var` in main, `!!` op minder dan 0,1% van de
   regels, geen `lateinit` in productiecode, geen `runBlocking`/`GlobalScope` in productiecode.
4. De Kotlin-specifieke valkuil van deze stack (tenant in Reactor Context versus coroutines) is herkend en vastgelegd
   (`ProposedRules.kt:35`; ADR 0020 over `ThreadLocal` en WebFlux).
5. Consistente tooling: ktlint-formattering afgedwongen, Gradle Kotlin DSL, Sonar, ArchUnit, pitest-poort in CI.

Zwak:

1. Compilerstrengheid is laag: geen `allWarningsAsErrors`, geen `extraWarnings`; hoeveel warnings er nu zijn, is
   niet gemeten (zie Niet geverifieerd).
2. De door Spring Boot aanbevolen vlag `-Xannotation-default-target=param-property` ontbreekt
   (`backend/build.gradle.kts:175-178`).
3. Een regel die de scope-valkuil vangt bestaat alleen als voorstel (`ProposedRules.kt:35`).
4. 7 onveilige casts in `main`, vooral bij het inlezen van tenantconfiguratie
   (`TenantFileLoader.kt:116,139,554`, `TenantModuleConfiguratie.kt:81,95`).
5. 20 `!!` in `main`, waarvan een deel op door de API als optioneel gemodelleerde velden (`uuid!!`, `url!!`).
6. Oude `stdlib-jdk8` in 13 build-bestanden en meerdere ktlint-regels uitgezet (wildcard imports,
   property-naming, import-ordering): minder consistent dan nodig.
7. Tests: 132 `lateinit` en 148 `.block(` / 81 `runBlocking` in tests, terwijl `kotlinx-coroutines-test` al een
   dependency is (`core/build.gradle.kts:74`). Dat is een testhygiëne-punt, geen productierisico.

## 3. Wat de primaire bronnen aanraden

- Spring Boot 4.2.0 Kotlin-pagina ([docs.spring.io/spring-boot/reference/features/kotlin.html](https://docs.spring.io/spring-boot/reference/features/kotlin.html)):
  minimaal Kotlin 2.2.x; gebruik `-Xannotation-default-target=param-property` om waarschuwingen door de annotatie-
  propagatie van Kotlin 2.2 te vermijden; `kotlin-spring` voor open klassen; `jackson-module-kotlin` verplicht;
  `@ConfigurationProperties` met constructor-binding op immutable data classes; JUnit en MockK worden aanbevolen
  (SpringMockK voor `@MockkBean`). De pagina noemt `-Xjsr305` niet.
- Spring Framework null-safety ([docs.spring.io/spring-framework/reference/languages/kotlin/null-safety.html](https://docs.spring.io/spring-framework/reference/languages/kotlin/null-safety.html)):
  Spring gebruikt JSpecify-annotaties; Kotlin handhaaft die vanaf 2.1 strikt. Gevolg voor ons: `-Xjsr305=strict`
  helpt alleen nog voor bibliotheken die JSR-305 gebruiken. Of dat in onze dependency-boom nog voorkomt is niet gemeten.
- Kotlin Java-interop ([kotlinlang.org/docs/java-interop.html](https://kotlinlang.org/docs/java-interop.html)):
  platformtypes (`T!`) schakelen null-controles uit; JSpecify wordt standaard als `strict` behandeld
  (`-Xjspecify-annotations`); `-Xjsr305=strict` wordt daar experimenteel genoemd; aanbevolen is publieke API's met
  expliciete typen te declareren.
- Kotlin Gradle compiler-opties ([kotlinlang.org/docs/gradle-compiler-options.html](https://kotlinlang.org/docs/gradle-compiler-options.html)):
  `allWarningsAsErrors` (standaard `false`), `extraWarnings` (standaard `false`), `progressiveMode`; `freeCompilerArgs`
  wordt op termijn gedeprecieerd ten gunste van getypeerde opties.
- Kotlin 2.4.0 en 2.4.20 ([kotlinlang.org/docs/whatsnew24.html](https://kotlinlang.org/docs/whatsnew24.html),
  [kotlinlang.org/docs/whatsnew2420.html](https://kotlinlang.org/docs/whatsnew2420.html)): context parameters en
  explicit backing fields stabiel; K1 verdwenen; `when`-via-invokedynamic standaard aan voor JVM 21+; Gradle 7.6.3 tot
  9.7.0 ondersteund. 2.4.20 noemt geen JVM-specifieke compilerversnelling en geen breaking changes voor de JVM-backend.
- Kotlin-releasepagina ([kotlinlang.org/docs/releases.html](https://kotlinlang.org/docs/releases.html)): 2.4.21 is een
  bugfixrelease van 2026-10-08; 2.5 staat gepland op 2026-12-02. Per zoekresultaat (niet zelf geopend); 2.4 wordt
  ondersteund tot 2027-12-03. We lopen dus niet achter, maar 2.5 komt eraan.
- Kotlin coding conventions ([kotlinlang.org/docs/coding-conventions.html](https://kotlinlang.org/docs/coding-conventions.html)):
  `val` waar mogelijk, read-only collecties, expressie-bodies; publieke leden die platformtypes teruggeven krijgen een
  expliciet Kotlin-type. De pagina noemt ktlint niet.
- Spring Framework coroutines-pagina ([docs.spring.io/spring-framework/reference/languages/kotlin/coroutines.html](https://docs.spring.io/spring-framework/reference/languages/kotlin/coroutines.html)):
  `Mono<T>` is `suspend fun(): T`, `Flux<T>` is `Flow<T>`; Reactor-context en tracing komen niet vanzelf in een coroutine
  mee: daarvoor is `PropagationContextElement` (met `io.micrometer:context-propagation`) of
  `Hooks.enableAutomaticContextPropagation()` nodig. Dit is precies het risico dat `ProposedRules.kt:35` benoemt.
- Explicit API mode ([kotlinlang.org/docs/api-guidelines-backward-compatibility.html](https://kotlinlang.org/docs/api-guidelines-backward-compatibility.html)):
  bedoeld voor bibliotheekauteurs die hun publieke API stabiel willen houden (expliciete zichtbaarheid en typen);
  de aanbeveling is gericht op bibliotheken, niet op applicaties. De precieze Gradle-syntax staat niet op die pagina.
- detekt ([github.com/detekt/detekt/releases](https://github.com/detekt/detekt/releases) en
  [detekt.dev/changelog-2.0.0](https://detekt.dev/changelog-2.0.0/)): laatste stabiele versie 1.23.8 (februari 2025,
  gebouwd tegen Kotlin 2.0.21); 2.0.0-alpha.4 (13 juni 2026) ondersteunt Kotlin 2.4.0 en JDK 25, maar is een alpha.
  Een stabiele 2.0.0 is niet gevonden (alleen zoekresultaat-snippets; niet bevestigd op de releasespagina).

### Prestatie

Er is geen bron gevonden die een prestatiewinst van Java-naar-Kotlin, of van coroutines boven Reactor, aantoont.
Kotlin compileert naar dezelfde JVM-bytecode en draait op dezelfde JIT. De enige gevonden meting
([baeldung.com/kotlin/kotlin-java-performance](https://www.baeldung.com/kotlin/kotlin-java-performance), via
zoekresultaat, niet zelf geopend) zag in een micro-benchmark Java ongeveer 12% sneller, toegeschreven aan extra
impliciete null-controles; dat is een micro-benchmark en zegt weinig over een I/O-gebonden WebFlux-backend. Er is geen
benchmark van coroutines tegen Reactor gevonden. Conclusie: voor "sneller" is geen bewijs; de performantie-
bepalers in deze backend (netwerk naar ZGW-API's, resilience4j-limieten) liggen elders. De repo heeft eigen
k6-performancetesten (`site/development/workflows/performance-testing.md`); alleen daarmee is een claim over snelheid
te toetsen. Het verwijderen van Kotlin-runtimecontroles via `-Xno-param-assertions` (genoemd in het voorbeeld op de
compileropties-pagina) raden we af: dat ruilt veiligheid voor een niet-aangetoond voordeel.

## 4. Antwoorden op de vragen

**(a) Hoeveel Kotlin/Java?** Spring-backend: 100% Kotlin (780 bestanden, 71.846 regels, waarvan 27.628 main en 43.718
test). Over alle JVM- en Gradle-code in de repo: 95,4% Kotlin, 2,4% Kotlin-script, 2,2% Java, 0,06% Groovy. De Java
is uitsluitend de Keycloak-provider (`keycloak/provider/`, 9 bestanden, 1.647 regels).

**(b) Slim gedaan?** Grotendeels ja (zie sterke punten in paragraaf 2). De zwakke punten zijn klein en goed te
verhelpen.

**(c) Onderzoeken en refactoren de moeite waard?** Ja, beperkt: de winst zit in stabiliteit (strengere compiler,
minder `!!` en casts) en consistentie (één vlaggenset, geen oude `stdlib-jdk8`), niet in snelheid. Een brede
herschrijving loont niet.

**(d) Voor- en nadelen per keuze**

| Keuze | Voordelen | Nadelen en risico's |
|---|---|---|
| Java (Keycloak-provider) naar Kotlin | Eén taal in de repo; null-safety | Provider draait in het Keycloak-image (Quarkus) en hangt aan interne SPI's (`KC-SERVICES0047`, `keycloak/provider/build.gradle.kts:62`); Kotlin-runtime moet mee in de jar of beschikbaar zijn (niet geverifieerd hoe dat in Keycloak uitpakt); releasetarget 21; de Java-build is al streng (`-Xlint:all -Werror`); 596 regels main, 1.051 regels test vervangen voor weinig winst. Niet zinvol. |
| `allWarningsAsErrors` aan | Compiler-waarschuwingen (deprecated API's, onveilige casts) worden niet genegeerd; sluit aan op de strengheid van de Java-kant | Eerst opruimen wat er nu is (omvang onbekend); elke Kotlin- of dependency-bump kan nieuwe warnings geven en een Renovate-PR laten falen; aanpak: per module, eerst alleen in CI, met `extraWarnings` apart meten |
| `-Xannotation-default-target=param-property` | Door Spring Boot aanbevolen; voorkomt annotatiewaarschuwingen en maakt het gedrag expliciet | Kan gedrag van annotaties op constructorproperties wijzigen (validatie, Jackson); eerst `mise run backend:test` en integratietests; laag tot middel risico |
| `stdlib-jdk8` verwijderen (13 build-bestanden) | Minder ruis; de Kotlin-plugin voegt de stdlib al toe | Triviaal; dat `stdlib-jdk8` leeg is sinds Kotlin 1.8 is hier niet uit een bron geverifieerd (controleer in de Kotlin-changelog vóór de PR) |
| `-Xjsr305=strict` handhaven of schrappen | Handhaven is veilig | Bij Spring 7 + JSpecify (Kotlin 2.1+ strikt) is de waarde afgenomen; schrappen zonder meting riskeert stille nullability-verzwakking in JSR-305-bibliotheken. Laten staan; hoogstens meten. |
| detekt toevoegen | Veel Kotlin-specifieke regels, complexiteit, `TooGenericExceptionCaught` | Stabiel 1.23.8 is gebouwd op Kotlin 2.0.21 en dus niet gegarandeerd compatibel met 2.4; 2.0 is alpha; overlap met Sonar (in gebruik) en ktlint; nieuwe controle moet volgens P-15 (`CODING_STANDARDS.md`) een principe bewaken en proportioneel zijn; baseline nodig voor ~71.000 regels. Later, na stabiele 2.0. |
| Gradle (2 Groovy-bestanden) naar Kotlin DSL | Volledig één DSL | 45 regels; `backend/gradle/license-report/build.gradle` is een licentierapport-pad dat Gradle-checksums raakt (`verification-metadata.xml`); winst verwaarloosbaar. Hooguit meenemen bij een toevallige wijziging. |
| Reactor volledig naar coroutines | Eenvormige stijl | Tenant, MDC en tracing reizen in de Reactor Context; Spring noemt zelf extra propagatie als vereiste; `ProposedRules.kt:35` waarschuwt hiervoor. De mix (suspend voor services, Reactor voor filters) is al de door Spring beschreven mapping. Geen bewijs van snelheidswinst. Niet zinvol. |
| Coroutine-scope-regel activeren (ArchUnit) | Vangt `runBlocking`/`GlobalScope`/`CoroutineScope(...)` in productie af; huidige code is al schoon (0 treffers in main) | Kleine regel plus proof-test in de bestaande opzet (`*RulesProofTest.kt`); ArchUnit ziet Kotlin-bytecode, controleer dat `runBlocking` herkend wordt. Laag risico. |
| Explicit API mode | Stabiele publieke API van bibliotheken | NL Portal is een applicatie; bron richt zich op bibliotheken. Raakt alle 459 main-bestanden met `public`-ruis. Alleen zinvol voor `core` als die als bibliotheek aan derden wordt geleverd; dat is niet vastgesteld. |
| Null-safety-hardening (`!!` en casts) | 20 `!!` en 7 casts weg: duidelijke foutmeldingen in plaats van NPE of `ClassCastException`; sluit aan op Sonar S6611 | Klein: ~15 bestanden in main; gedrag mag niet veranderen; vereist testgevallen per vervangen `!!` (past in `tdd`). Zinvol. |
| MockK i.p.v. Mockito-Kotlin | Spring Boot beveelt MockK aan | 97 + enkele honderden `mockito`-regels herschrijven; pitest-/Sonar-effecten; geen aantoonbare productiewinst. Niet zinvol. |
| `runTest` / minder `runBlocking` en `.block()` in tests | Snellere, deterministischere tests; `kotlinx-coroutines-test` staat er al | Reactor Context en virtuele tijd mixen is lastig; opportunistisch per testbestand, niet in één sweep. Later. |

**(e) Impact per wijziging**

| Wijziging | Omvang | Risico | CI / pitest / ArchUnit | Afhankelijk van Boot-upgrade |
|---|---|---|---|---|
| `stdlib-jdk8` weg | 13 `.kts` | zeer laag | `verification-metadata.xml` mogelijk herschrijven (`mise run security:verify-dependencies`) | nee |
| Warnings meten (`extraWarnings`, `allWarningsAsErrors` lokaal) | 1 bestand (`backend/build.gradle.kts`) plus opruimen: onbekend | laag (meting); middel bij afdwingen | `mise run backend:build`/`lint`; pitest niet geraakt | nee |
| `-Xannotation-default-target=param-property` | 1 regel + testrun | laag tot middel | volledige `mise run test` en integratietests; pitest-`core` | volgt Spring Boot-aanbeveling 4.2 |
| Coroutine-scope-ArchUnit-regel activeren | 1 regel in `ArchitectureRules.kt` + proof-test | laag | raakt alleen `architecture-test` (`mise run arch-check`) | nee |
| `!!`/cast-opruiming | ~15 bestanden main (20 `!!`, 7 casts) | laag-middel (gedragsbehoud) | pitest-gate raakt alleen `core` (`TenantSchema.kt`, `TenantFileLoader.kt`); `backend:pitest-diff` draaien | nee |
| Kotlin 2.5 (gepland 2026-12-02) | `kotlinVersion` in `gradle.properties` | laag-middel | `mise.lock`/verificatie niet geraakt; wel alle modules hercompileren | Boot 4.2.0 beheert de Kotlin-versie niet hier (we pinnen zelf); controleer Boot-compatibiliteit |
| detekt invoeren | nieuwe plugin, config, baseline | middel (ruis, onderhoud) | nieuwe CI-stap; P-15 | wacht op stabiele 2.0 |
| Java-provider naar Kotlin | 9 bestanden, 1.647 regels + build | middel | Keycloak-integratietests (`keycloak/integratietest/*.mjs`) | nee |
| Explicit API mode | 459 main-bestanden | middel (churn) | compileert niet zonder alle `public` te annoteren | nee |
| Reactor naar coroutines | tientallen bestanden | hoog | tenant-isolatie (ASVS, tenancy-regels) | nee |

**(f) Aanbevolen volgorde**

Zinvol (nu):
1. `extraWarnings` en `allWarningsAsErrors` lokaal meten: eerst weten hoeveel warnings er zijn (geen bewijs nu); daarna
   per module afdwingen, eerst in `core`.
2. `-Xannotation-default-target=param-property` toevoegen, mits de meting uit stap 1 de waarschuwing laat zien.
3. `stdlib-jdk8` weg (na controle in de Kotlin-changelog).
4. `!!` en onveilige casts vervangen (`TenantSchema.kt`, `OpenKlant2Service.kt`, `OpenProductService.kt`,
   `TenantFileLoader.kt`, `TenantModuleConfiguratie.kt`).
5. ArchUnit-regel `noNewCoroutineScopes` activeren.

Later (na een trigger):
6. detekt, zodra 2.0 stabiel is en Sonar een aantoonbaar gat laat; dan als eigen ticket met baseline.
7. `runTest`/minder `runBlocking` in tests, per testbestand, bij het aanraken.
8. Kotlin 2.5 (na 2026-12-02), met de vlaggenset uit stap 1-2.

Niet zinvol:
9. Java-provider naar Kotlin.
10. Explicit API mode (tenzij `core` als bibliotheek wordt gepubliceerd: dan eerst vaststellen).
11. MockK-migratie.
12. Reactor naar coroutines volledig; Gradle Groovy-bestanden van 45 regels.
13. `-Xno-param-assertions` voor "snelheid".

Dit is een voorstel; er is niets gewijzigd. Volgens `AGENTS.md` (Hard rules, Workflow) loopt uitvoering per wijziging
via een eigen issue, branch en `tdd`; stappen 1-3 zijn een bundelbare `chore/`-PR.

## 5. Niet geverifieerd / onbekend

- Het aantal Kotlin-compilerwaarschuwingen van de huidige build: er is niets gebouwd. Onbekend is niet nul.
- Of `-Xjsr305=strict` nog effect heeft (welke JSR-305-bibliotheken in de classpath zitten) en hoe `jvmTarget` uit de
  toolchain volgt (niet uit een bron gehaald).
- Of `stdlib-jdk8` inhoudelijk leeg is (niet in een Kotlin-bron gecontroleerd), en of Keycloak een Kotlin-runtime voor
  providers meelevert of dat de jar die zelf moet bevatten.
- Of `core` of andere modules als bibliotheek buiten dit repo worden gebruikt (bepaalt of explicit API mode zin heeft).
- De licentiekop is niet van de regeltellingen afgetrokken (~15 regels per bestand, ruw geschat; niet gemeten).
- Exhaustiviteit per `when` (40 `else ->` in main) en de 93 `Any`-gebruiken zijn geteld, niet beoordeeld.
- Het gebruik van platformtypes uit Java-bibliotheken: geen tool kan dat in deze repo tellen; niet beoordeeld.
- De Mockito/AssertJ-verdeling is alleen op importregels geteld; testdekking en pitest-score zijn niet gemeten.
- Externe claims uit zoekresultaten die niet zelf zijn geopend: Kotlin 2.4.21-datum en ondersteuningsvenster, detekt
  2.0.0-alpha.4 en de "geen stabiele 2.0.0"-conclusie, de ~12%-Java-sneller-meting van Baeldung.
- Of Spring Boot 4.2.0 de Kotlin-versie zelf beheert (we pinnen `kotlinVersion` in `gradle.properties`); de
  Boot-pagina zegt "minimaal 2.2.x".
- Geen runtime- of buildtijdmetingen: er is geen bewijs voor snelheidswinst of -verlies door welke keuze dan ook.
