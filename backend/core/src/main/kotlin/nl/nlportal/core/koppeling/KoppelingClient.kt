/*
 * Copyright 2026 PinkRoccade Local Government B.V.
 *
 * Licensed under EUPL, Version 1.2 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package nl.nlportal.core.koppeling

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.reactive.asFlow
import kotlinx.coroutines.reactor.awaitSingleOrNull
import nl.nlportal.core.modulestatus.ModuleStatusRegistry
import nl.nlportal.core.modulestatus.Oorzaak
import nl.nlportal.core.modulestatus.Runbook
import nl.nlportal.core.tenancy.CorrelatieMdc
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.tenancy.TenantContext
import org.springframework.core.ParameterizedTypeReference
import org.springframework.core.codec.DecodingException
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.core.io.buffer.DataBufferUtils
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.UnsupportedMediaTypeException
import org.springframework.web.reactive.function.client.ClientResponse
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono
import reactor.core.publisher.Sinks
import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.time.Duration
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * De diepe client voor één koppeling van één tenant: generiek ophalen en muteren met de authenticatie van die
 * koppeling, één foutvorm ([KoppelingException], RFC 9457) en één pagineringsvorm ([ResultPage]).
 *
 * Een [WebClient] komt niet buiten deze klasse. Een pad of een URL die de bron teruggaf ([ResultPage.next]) wordt
 * alleen gevolgd onder de basis-URL van de koppeling (zie [HostBinding]); er worden geen headers of bodies gelogd.
 * Een body is JSON (`Content-Type: application/json`), tenzij de aanroeper per aanroep zelf een content-type meegeeft (bijvoorbeeld
 * `application/merge-patch+json`); bytes en streaming bouwt T14 als eigen pad.
 * Verkrijg een client via [KoppelingRegister.current].
 *
 * Elke aanroep legt de uitkomst vast als passieve modulestatus (ADR 0030, besluit 4), onder de sleutel (OIN, [module], [naam]): [module] is de
 * eerste parameter van [KoppelingRegister.current], de API is de naam van de koppeling in het tenantbestand. Een 4xx van de bron is
 * bereikbaar; een 401 of 403 is `TOEGANG_GEWEIGERD`; netwerk, timeout, 5xx, een onbruikbaar antwoord, de limiet en een open circuit breaker
 * zijn `UNREACHABLE`. Een host-binding (gewogen vóór de aanroep) en de paginalimiet (na de aanroepen, in [volledigOfFout]) zijn geen
 * storing van de bron en leggen niets vast.
 */
class KoppelingClient internal constructor(
    val naam: String,
    private val oin: Oin,
    private val basis: URI,
    private val webClient: WebClient,
    private val bewaker: KoppelingBewaker,
    private val eigenHeader: String? = null,
    private val status: ModuleStatusRegistry = ModuleStatusRegistry(),
    private val module: String = naam,
    private val apiVersie: ApiVersieControle? = null,
) {
    /** Dezelfde client (zelfde verbinding, limiet en circuit breaker) die zijn status onder [module] vastlegt; het register zet dit per aanroep van `current`. */
    internal fun voorModule(module: String) = KoppelingClient(naam, oin, basis, webClient, bewaker, eigenHeader, status, module, apiVersie)

    /** Dezelfde client, die bij elk geslaagd antwoord de `API-version`-header toetst aan [controle] en een afwijking logt (het antwoord blijft ongewijzigd); `null` toetst niets. */
    fun metApiVersie(controle: ApiVersieControle?) = KoppelingClient(naam, oin, basis, webClient, bewaker, eigenHeader, status, module, controle)

    internal fun bindMetrics(
        registry: io.micrometer.core.instrument.MeterRegistry,
        oin: Oin,
    ) = bewaker.bindMetrics(registry, oin)

    suspend fun <T : Any> get(
        pad: String,
        type: ParameterizedTypeReference<T>,
        query: Map<String, List<String>> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
    ): T = uitvoeren(HttpMethod.GET, pad, query, headers, null, type)

    /** Alle pagina's samen; stopt met een fout na [maxPaginas] pagina's, zodat een bron niet eindeloos kan doorverwijzen. */
    suspend fun <T : Any> getAllPages(
        pad: String,
        type: ParameterizedTypeReference<ResultPage<T>>,
        query: Map<String, List<String>> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
        maxPaginas: Int = MAX_PAGINAS,
    ): List<T> = volledigOfFout(getPagesTotGrens(pad, type, query, headers, maxPaginas))

    /**
     * Alle pagina's tot [maxPaginas]. Heeft de bron er meer, dan stopt dit zonder fout: [BegrensdeLijst.afgekapt] is dan `true` en de
     * afkap staat als waarschuwing in de log (met de koppelingsnaam en het aantal bronitems, zonder pad of query). De aanroeper beslist
     * wat een onvolledige lijst betekent; negeer de vlag nooit stilzwijgend.
     */
    suspend fun <T : Any> getPagesTotGrens(
        pad: String,
        type: ParameterizedTypeReference<ResultPage<T>>,
        query: Map<String, List<String>> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
        maxPaginas: Int = MAX_PAGINAS,
    ): BegrensdeLijst<T> =
        pagesTotGrens(maxPaginas) { nummer, volgende ->
            get(volgende ?: pad, type, if (nummer == 1) query else emptyMap(), headers)
        }

    /**
     * De pager: roept [haal] aan per pagina (`nummer` telt vanaf 1; `volgende` is de `next` van de vorige pagina en bij de eerste pagina
     * `null`) tot [Pagina.next] `null` is of [maxPaginas] pagina's zijn gelezen. Zo werkt zowel een `next`-URL (GET) als een paginanummer
     * (zoeken via POST). Haalt de callback een `next`-URL op, dan gaat dat via een aanroep van deze client en is de host-binding daar
     * al afgedwongen. Heeft de bron meer, dan is het resultaat [BegrensdeLijst.Afgekapt]: negeer dat nooit stilzwijgend, maar gebruik
     * [volledigOfFout] of toon het de gebruiker.
     */
    suspend fun <T : Any> pagesTotGrens(
        maxPaginas: Int = MAX_PAGINAS,
        haal: suspend (nummer: Int, volgende: String?) -> Pagina<T>,
    ): BegrensdeLijst<T> = lees(maxPaginas) { nummer, volgende -> haal(nummer, volgende) } ?: throw fout(KoppelingFoutsoort.ANTWOORD_ONBRUIKBAAR, null)

    /**
     * De eerste [aantal] items van een gepagineerde zoekvraag (of alle als de bron er minder heeft): leest pagina's via [haal] (`nummer`
     * vanaf 1) tot er genoeg items zijn of de bron geen volgende pagina meer geeft. Past dat niet binnen de paginagrens, dan volgt een
     * [KoppelingException] van soort [KoppelingFoutsoort.PAGINA_LIMIET], nooit een stil kortere lijst. Het resultaat kan meer dan [aantal]
     * items bevatten (een hele laatste pagina); de aanroeper kapt zelf af.
     */
    suspend fun <T : Any> pagesTotAantal(
        aantal: Int,
        haal: suspend (nummer: Int) -> ResultPage<T>,
    ): List<T> {
        var gelezen = 0
        return volledigOfFout(
            pagesTotGrens { nummer, _ ->
                val pagina = haal(nummer)
                gelezen += pagina.items.size
                // Genoeg gelezen: de pager stopt zodra `next` ontbreekt.
                if (gelezen >= aantal) pagina.copy(next = null) else pagina
            },
        )
    }

    /**
     * Als [pagesTotGrens], maar een 404 van de bron op de eerste pagina of een `null` van [haal] op de eerste pagina geeft `null` (de bron
     * kent de lijst niet). Een 404 of `null` op een latere pagina blijft een [KoppelingException]: dan is de lijst halverwege verdwenen.
     */
    suspend fun <T : Any> pagesTotGrensOfNull(
        maxPaginas: Int = MAX_PAGINAS,
        haal: suspend (nummer: Int, volgende: String?) -> Pagina<T>?,
    ): BegrensdeLijst<T>? = lees(maxPaginas, haal)

    /**
     * De items van een [BegrensdeLijst.Volledig]; een [BegrensdeLijst.Afgekapt] wordt een fout van het faalbeleid (soort
     * [KoppelingFoutsoort.PAGINA_LIMIET]), nooit een stil kortere lijst. Een aanroeper vangt die fout niet zelf.
     */
    fun <T> volledigOfFout(lijst: BegrensdeLijst<T>): List<T> =
        when (lijst) {
            is BegrensdeLijst.Volledig -> lijst.items
            is BegrensdeLijst.Afgekapt -> throw paginaLimietBereikt()
        }

    private suspend fun <T : Any> lees(
        maxPaginas: Int,
        haal: suspend (Int, String?) -> Pagina<T>?,
    ): BegrensdeLijst<T>? {
        val resultaat = mutableListOf<T>()
        var volgende: String? = null
        var nummer = 0
        while (nummer == 0 || volgende != null) {
            if (nummer >= maxPaginas) {
                logger.warn { "Koppeling '$naam': lijst afgekapt na $maxPaginas pagina's (${resultaat.size} items gelezen)" }
                return BegrensdeLijst.Afgekapt(resultaat, limiet = maxPaginas)
            }
            nummer++
            val pagina = haalPagina(nummer, volgende, haal) ?: return null
            resultaat += pagina.items
            volgende = pagina.next
        }
        return BegrensdeLijst.Volledig(resultaat)
    }

    /** Een pagina; alleen op de eerste pagina is een 404 of `null` "de lijst bestaat niet" (`null`), daarna een fout. */
    private suspend fun <T : Any> haalPagina(
        nummer: Int,
        volgende: String?,
        haal: suspend (Int, String?) -> Pagina<T>?,
    ): Pagina<T>? {
        val pagina =
            try {
                haal(nummer, volgende)
            } catch (e: KoppelingException) {
                if (nummer == 1 && e.soort in BRON_ANTWOORDT && e.status == HttpStatus.NOT_FOUND.value()) return null
                throw e
            }
        return pagina ?: if (nummer == 1) null else throw fout(KoppelingFoutsoort.ANTWOORD_ONBRUIKBAAR, null)
    }

    suspend fun <B : Any, T : Any> post(
        pad: String,
        body: B,
        type: ParameterizedTypeReference<T>,
        headers: Map<String, String> = emptyMap(),
        query: Map<String, List<String>> = emptyMap(),
    ): T = uitvoeren(HttpMethod.POST, pad, query, headers, body, type)

    /**
     * De absolute URL van [pad] onder de basis-URL van deze koppeling, bijvoorbeeld als waarde van een filter (`zaak=<URL>`).
     * Een pad of URL buiten de basis-URL wordt geweigerd met een [KoppelingException] (zie [HostBinding]).
     */
    fun url(pad: String): String = bind(pad, emptyMap()).toString()

    suspend fun <B : Any, T : Any> put(
        pad: String,
        body: B,
        type: ParameterizedTypeReference<T>,
        headers: Map<String, String> = emptyMap(),
    ): T = uitvoeren(HttpMethod.PUT, pad, emptyMap(), headers, body, type)

    suspend fun <B : Any, T : Any> patch(
        pad: String,
        body: B,
        type: ParameterizedTypeReference<T>,
        headers: Map<String, String> = emptyMap(),
    ): T = uitvoeren(HttpMethod.PATCH, pad, emptyMap(), headers, body, type)

    suspend fun delete(
        pad: String,
        headers: Map<String, String> = emptyMap(),
    ) {
        uitvoerenZonderAntwoord(HttpMethod.DELETE, pad, headers)
    }

    /**
     * Een groot antwoord (een document) als stroom van [DataBuffer]s, zonder het geheel in het geheugen te laden. Dezelfde garanties
     * als een gewone aanroep: tenantcontrole, host-binding, geen redirects, geen eigen autorisatieheaders en één foutvorm (een foutstatus
     * wordt een [KoppelingException] zonder de body van de bron).
     *
     * Een stroom heeft een eigen limiet (`maxGelijktijdigeStromen`) naast die van de metadata-aanroepen. De circuit breaker en de
     * timeout beoordelen de bron tot en met de eerste respons; daarna geldt alleen een stiltetimeout tussen twee brokken (ook als de
     * afnemer niet afneemt). Zo'n timeout of een annulering telt niet als storing van de bron; de plek in de limiet komt wel vrij.
     *
     * Een buffer die Reactor nog vasthoudt bij annuleren of een fout wordt vrijgegeven. Tot [STROOM_BUFFER] brokken in de brug naar de
     * [Flow] gaan bij annuleren verloren zonder vrijgave (vervolgwerk). De aanroeper geeft elke ontvangen buffer vrij
     * (bijvoorbeeld met `DataBufferUtils.release`) of geeft de stroom door aan een antwoord dat dat doet.
     */
    suspend fun getStream(
        pad: String,
        accept: MediaType? = null,
        query: Map<String, List<String>> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
    ): Flow<DataBuffer> {
        val doel = voorbereiden(pad, query, headers)
        val koptekstOntvangen = AtomicBoolean(false)
        val stroom =
            bewaker
                .beschermdStroom { fase ->
                    val respons = Sinks.empty<Void>()
                    webClient
                        .get()
                        .uri(doel)
                        .headers { koppen -> headers.forEach { (naam, waarde) -> koppen.set(naam, waarde) } }
                        // Altijd een eigen Accept: een standaard van de koppeling (application/json) past niet bij een download.
                        .accept(accept ?: MediaType.ALL)
                        .exchangeToFlux { antwoord ->
                            if (antwoord.statusCode().is2xxSuccessful) {
                                fase.koptekstOntvangen()
                                koptekstOntvangen.set(true)
                                legStatusVast(null)
                                respons.tryEmitEmpty()
                                antwoord.bodyToFlux(DataBuffer::class.java)
                            } else {
                                foutAntwoord<DataBuffer>(antwoord).flux()
                            }
                        }.timeout(eersteResponsTimeout(respons.asMono())) { Mono.delay(bewaker.timeout) }
                        .doOnDiscard(DataBuffer::class.java) { DataBufferUtils.release(it) }
                        .onErrorMap { zetOm(it) }
                }.doOnError { fout ->
                    // Na de eerste respons zegt een fout (een stilte, een trage afnemer) niets over de bron; de breaker beoordeelt dat ook niet.
                    if (fout is KoppelingException && !koptekstOntvangen.get()) legStatusVast(fout)
                }
        return stroom.asFlow().buffer(STROOM_BUFFER)
    }

    /** Eerst de tijd tot de eerste respons, daarna de stilte tot het eerste brok; de timeout van de eerste respons loopt niet door. */
    private fun eersteResponsTimeout(respons: Mono<Void>): Mono<Long> =
        Mono
            .firstWithSignal(
                Mono.delay(bewaker.timeout).map { true },
                respons.then(Mono.just(false)),
            ).flatMap { teLaat -> if (teLaat) Mono.just(0L) else Mono.delay(bewaker.timeout) }

    /** Of [url] een absolute URL onder de basis-URL van deze koppeling is (host-binding); er wordt niets aangeroepen. */
    fun beheertUrl(url: String): Boolean {
        val absoluut = runCatching { URI(url).isAbsolute }.getOrDefault(false)
        return absoluut && runCatching { HostBinding.oplossen(basis, url) }.isSuccess
    }

    /**
     * De ene plek waar een aanroep met antwoordbody wordt uitgevoerd. De publieke werkwoorden geven [type] als gewoon argument door
     * (geen lambda die het vastlegt): zo blijven ze tail calls en krijgt alleen deze functie een coroutine-toestandsmachine.
     */
    private suspend fun <T : Any> uitvoeren(
        methode: HttpMethod,
        pad: String,
        query: Map<String, List<String>>,
        headers: Map<String, String>,
        body: Any?,
        type: ParameterizedTypeReference<T>,
    ): T {
        val doel = voorbereiden(pad, query, headers)
        val aanroep = verzenden(methode, doel, headers, body) { it.bodyToMono(type) }
        return metStatus { bewaker.beschermd(aanroep).awaitSingleOrNull() ?: throw fout(KoppelingFoutsoort.ANTWOORD_ONBRUIKBAAR, null) }
    }

    /** Als [uitvoeren], voor een aanroep zonder antwoordbody (verwijderen): de body van het antwoord wordt weggegooid. */
    private suspend fun uitvoerenZonderAntwoord(
        methode: HttpMethod,
        pad: String,
        headers: Map<String, String>,
    ) {
        val doel = voorbereiden(pad, emptyMap(), headers)
        val aanroep = verzenden(methode, doel, headers, null) { it.releaseBody().thenReturn(Unit) }
        metStatus { bewaker.beschermd(aanroep).awaitSingleOrNull() ?: throw fout(KoppelingFoutsoort.ANTWOORD_ONBRUIKBAAR, null) }
    }

    /** Voert [blok] (de echte aanroep van de bron) uit en legt de uitkomst vast als modulestatus; de fout gaat ongewijzigd door. */
    private inline fun <T> metStatus(blok: () -> T): T =
        try {
            blok().also { legStatusVast(null) }
        } catch (e: KoppelingException) {
            legStatusVast(e)
            throw e
        }

    /**
     * De definitie van "bereikbaar" voor de passieve status. `null` is een geslaagde aanroep. Alleen aanroepen van de bron komen hier
     * langs: een host-binding en de paginalimiet worden buiten die aanroepen gegooid en tellen dus niet als storing.
     */
    private fun legStatusVast(fout: KoppelingException?) {
        val oorzaak = oorzaakVan(fout)
        when {
            oorzaak == null -> {
                status.recordSuccess(oin, module, naam)
            }

            else -> {
                if (oorzaak == Oorzaak.TOEGANG_GEWEIGERD && fout != null) {
                    // De fijne oorzaak blijft in de log, met het correlatieId; de inwoner krijgt alleen KOPPELING_FOUT (ADR 0030, besluit 6).
                    CorrelatieMdc.metCorrelatieId(fout.correlatieId) {
                        logger.warn { "Koppeling '$naam': toegang geweigerd door de bron (${fout.status}, referentie ${fout.correlatieId}). ${Runbook.VERWIJZING}" }
                    }
                }
                status.recordFailure(oin, module, naam, oorzaak)
            }
        }
    }

    /** De oorzaak van een mislukte aanroep van de bron; `null` is bereikbaar (een geslaagde aanroep of een 4xx behalve 401 en 403). */
    private fun oorzaakVan(fout: KoppelingException?): Oorzaak? =
        when {
            fout == null || bronBereikbaar(fout) -> null
            toegangGeweigerd(fout) -> Oorzaak.TOEGANG_GEWEIGERD
            else -> Oorzaak.UNREACHABLE
        }

    /**
     * Eén lichte aanroep (`GET` op de basis-URL) voor de actieve gezondheidscontrole (#667): `null` als de bron antwoordt, anders de oorzaak,
     * met dezelfde definitie van bereikbaar als de passieve stand. Loopt bewust buiten de limiet en de circuit breaker van de koppeling om, binnen
     * [timeout]: een falende controle mag een echte aanroep niet laten openklappen of een plek in de limiet innemen, en een open breaker mag het
     * herstel van de bron niet voor de controle verbergen. Legt zelf niets vast: het register legt de uitkomst vast per koppeling (`ModuleStatusRegistry.recordControle`). Draait zonder request, dus zonder tenantcontext.
     */
    internal suspend fun controleer(timeout: Duration): Oorzaak? =
        try {
            val aanroep =
                verzenden(HttpMethod.GET, bind("", emptyMap()), emptyMap(), null) { it.releaseBody().thenReturn(Unit) }
                    .timeout(timeout)
                    .onErrorMap { zetOm(it) }
            aanroep.awaitSingleOrNull()
            null
        } catch (e: KoppelingException) {
            // Netwerkfout of time-out van de controle: de bron antwoordde niet.
            oorzaakVan(e)
        }

    /** Een 4xx van de bron (behalve 401 en 403) betekent dat de bron antwoordt. */
    private fun bronBereikbaar(fout: KoppelingException) = fout.soort in BRON_ANTWOORDT && fout.status in 400..499 && !toegangGeweigerd(fout)

    private fun toegangGeweigerd(fout: KoppelingException) = fout.soort == KoppelingFoutsoort.TOEGANG_GEWEIGERD

    /** Bouwt de aanroep (nog niet gestart); de gedeelde kern van [uitvoeren] en [uitvoerenZonderAntwoord]. */
    private fun <T : Any> verzenden(
        methode: HttpMethod,
        doel: URI,
        headers: Map<String, String>,
        body: Any?,
        succes: (ClientResponse) -> Mono<T>,
    ): Mono<T> =
        webClient
            .method(methode)
            .uri(doel)
            .headers { koppen ->
                headers.forEach { (naam, waarde) -> koppen.set(naam, waarde) }
                // Een body is json, tenzij de aanroeper zelf een content-type geeft. Vooraf gezet: een koppeling die verzoeken
                // ondertekent (gcs-v1-hmac) tekent het content-type mee, en dat staat anders pas na het filter op het verzoek.
                if (body != null && koppen.contentType == null) koppen.contentType = MediaType.APPLICATION_JSON
            }.let { if (body != null) it.bodyValue(body) else it }
            .exchangeToMono { antwoord ->
                if (antwoord.statusCode().is2xxSuccessful) {
                    apiVersie?.controleer(naam, antwoord.headers().asHttpHeaders().getFirst(API_VERSION_HEADER))
                    succes(antwoord)
                } else {
                    foutAntwoord(antwoord)
                }
            }.timeout(bewaker.timeout)
            .onErrorMap { zetOm(it) }

    /** De controles vooraf, gedeeld door elke aanroep: de tenant, de headers en de host-binding; geeft het doel. */
    private suspend fun voorbereiden(
        pad: String,
        query: Map<String, List<String>>,
        headers: Map<String, String>,
    ): URI {
        // Een client hoort bij één tenant: een bewaarde client mag nooit voor een andere tenant aanroepen.
        check(TenantContext.current() == oin) { "Koppeling '$naam' hoort bij een andere tenant dan de huidige" }
        val verboden = if (eigenHeader == null) VERBODEN_HEADERS else VERBODEN_HEADERS + eigenHeader.lowercase()
        headers.keys.firstOrNull { it.lowercase() in verboden }?.let {
            throw KoppelingConfiguratieException("Header '$it' hoort bij de koppeling en kan niet per aanroep worden gezet")
        }
        return bind(pad, query)
    }

    private fun bind(
        pad: String,
        query: Map<String, List<String>>,
    ): URI =
        try {
            HostBinding.oplossen(basis, pad, query)
        } catch (e: IllegalArgumentException) {
            // De reden noemt nooit de URL zelf: een door de bron aangeleverde URL kan een geheim bevatten.
            logger.warn { "Koppeling '$naam': URL geweigerd (${e.message})" }
            throw fout(KoppelingFoutsoort.HOST_BINDING, e)
        }

    private fun <T : Any> foutAntwoord(antwoord: ClientResponse): Mono<T> {
        val status = antwoord.statusCode()
        val contentType = antwoord.headers().contentType().orElse(null)
        return antwoord
            .bodyToMono(ByteArray::class.java)
            .defaultIfEmpty(ByteArray(0))
            .onErrorReturn(ByteArray(0))
            .flatMap { Mono.error(bronFout(status, contentType, it)) }
    }

    private fun bronFout(
        status: HttpStatusCode,
        contentType: MediaType?,
        body: ByteArray,
    ): KoppelingException {
        val probleem = if (contentType != null && PROBLEM_JSON.isCompatibleWith(contentType)) parseProbleem(body) else null
        val fout =
            if (status.value() == HttpStatus.UNAUTHORIZED.value() || status.value() == HttpStatus.FORBIDDEN.value()) {
                // Onze eigen credentials bij de bron zijn geweigerd: een eigen soort, zodat dit nooit voor een sessiefout of een gewone 4xx kan doorgaan.
                if (probleem != null) {
                    KoppelingException(naam, KoppelingFoutsoort.TOEGANG_GEWEIGERD, probleem.copy(status = status.value()))
                } else {
                    KoppelingException.gesynthetiseerd(naam, KoppelingFoutsoort.TOEGANG_GEWEIGERD, status.value())
                }
            } else if (probleem != null) {
                KoppelingException(naam, KoppelingFoutsoort.BRON_PROBLEEM, probleem)
            } else {
                // Een 4xx blijft zichtbaar voor de module (bijvoorbeeld 404); alles anders is voor ons een slechte bron.
                val eigen = if (status.is4xxClientError) status.value() else KoppelingFoutsoort.BRON_NIET_CONFORM.status
                KoppelingException.gesynthetiseerd(naam, KoppelingFoutsoort.BRON_NIET_CONFORM, eigen)
            }
        CorrelatieMdc.metCorrelatieId(fout.correlatieId) {
            logger.warn { "Koppeling '$naam': bron antwoordde ${status.value()} (${fout.soort}, referentie ${fout.correlatieId})" }
        }
        return fout
    }

    /** Geldig als het een JSON-object is met een numerieke `status` (400-599) en tekstwaarden voor `type`, `title`, `detail` en `instance`. */
    private fun parseProbleem(body: ByteArray): KoppelingProblem? =
        runCatching {
            val knoop = MAPPER.readTree(body)
            if (!knoop.isObject) return@runCatching null
            val status = knoop.veld("status")?.takeIf { it.isInt }?.intValue()
            if (status == null || status !in 400..599) return@runCatching null
            KoppelingProblem(
                type = knoop.tekst("type")?.let { URI.create(it) } ?: URI.create("about:blank"),
                title = knoop.tekst("title") ?: "Onbekend probleem",
                status = status,
                detail = knoop.tekst("detail"),
                instance = knoop.tekst("instance")?.let { URI.create(it) },
            )
        }.getOrNull()

    private fun JsonNode.veld(veld: String): JsonNode? = get(veld)?.takeIf { !it.isNull }

    /** De tekstwaarde van een veld; een veld dat geen tekst is, geeft een fout (`stringValue()`) en dus een niet-conform probleem. */
    private fun JsonNode.tekst(veld: String): String? = veld(veld)?.stringValue()

    private fun zetOm(fout: Throwable): Throwable =
        when (fout) {
            is KoppelingException -> {
                fout
            }

            is TimeoutException -> {
                metLog(fout(KoppelingFoutsoort.TIMEOUT, fout))
            }

            is JacksonException, is DecodingException, is UnsupportedMediaTypeException -> {
                metLog(fout(KoppelingFoutsoort.ANTWOORD_ONBRUIKBAAR, fout))
            }

            else -> {
                metLog(fout(KoppelingFoutsoort.NETWERK, fout))
            }
        }

    private fun metLog(fout: KoppelingException): KoppelingException {
        CorrelatieMdc.metCorrelatieId(fout.correlatieId) { logger.warn { "Koppeling '$naam': ${fout.soort} (referentie ${fout.correlatieId})" } }
        return fout
    }

    /** De fout voor een bron die meer pagina's blijft geven dan de limiet. Geen storing van de bron: zie [KoppelingFoutsoort.PAGINA_LIMIET]. */
    private fun paginaLimietBereikt(): KoppelingException = fout(KoppelingFoutsoort.PAGINA_LIMIET, null)

    private fun fout(
        soort: KoppelingFoutsoort,
        oorzaak: Throwable?,
    ) = KoppelingException.gesynthetiseerd(naam, soort, cause = oorzaak)

    companion object {
        /** Het maximum aantal pagina's dat [getAllPages] volgt; een bron die blijft doorverwijzen geeft daarna een fout. */
        const val MAX_PAGINAS = 100

        /** Brokken die tussen de bron en de afnemer mogen wachten; klein, want bij annuleren gaan ze verloren. */
        const val STROOM_BUFFER = 4

        private const val API_VERSION_HEADER = "API-version"

        private val logger = KotlinLogging.logger {}
        private val MAPPER: JsonMapper = JsonMapper.builder().build()
        private val PROBLEM_JSON: MediaType = MediaType.APPLICATION_PROBLEM_JSON
        private val VERBODEN_HEADERS =
            setOf(HttpHeaders.AUTHORIZATION, HttpHeaders.PROXY_AUTHORIZATION, HttpHeaders.COOKIE, HttpHeaders.HOST).map { it.lowercase() }.toSet()
    }
}

/** Gemak zonder typereferentie: roept alleen de functie met een typereferentie aan, zodat er geen `WebClient` in de module komt. */
suspend inline fun <reified T : Any> KoppelingClient.get(
    pad: String,
    query: Map<String, List<String>> = emptyMap(),
    headers: Map<String, String> = emptyMap(),
): T = get(pad, typeReferentie<T>(), query, headers)

/** Eén pagina. Volg [ResultPage.next] met nogmaals deze functie; een URL buiten de basis-URL wordt geweigerd. */
suspend inline fun <reified T : Any> KoppelingClient.getPage(
    pad: String,
    query: Map<String, List<String>> = emptyMap(),
    headers: Map<String, String> = emptyMap(),
): ResultPage<T> = get(pad, typeReferentie<ResultPage<T>>(), query, headers)

suspend inline fun <reified T : Any> KoppelingClient.getAllPages(
    pad: String,
    query: Map<String, List<String>> = emptyMap(),
    headers: Map<String, String> = emptyMap(),
): List<T> = getAllPages(pad, typeReferentie<ResultPage<T>>(), query, headers)

suspend inline fun <reified T : Any> KoppelingClient.getPagesTotGrens(
    pad: String,
    query: Map<String, List<String>> = emptyMap(),
    headers: Map<String, String> = emptyMap(),
    maxPaginas: Int = KoppelingClient.MAX_PAGINAS,
): BegrensdeLijst<T> = getPagesTotGrens(pad, typeReferentie<ResultPage<T>>(), query, headers, maxPaginas)

suspend inline fun <reified B : Any, reified T : Any> KoppelingClient.post(
    pad: String,
    body: B,
    headers: Map<String, String> = emptyMap(),
    query: Map<String, List<String>> = emptyMap(),
): T = post(pad, body, typeReferentie<T>(), headers, query)

/** De typereferentie voor [T], met de generieke parameters bewaard (`ResultPage<Zaak>`). */
inline fun <reified T : Any> typeReferentie(): ParameterizedTypeReference<T> = object : ParameterizedTypeReference<T>() {}