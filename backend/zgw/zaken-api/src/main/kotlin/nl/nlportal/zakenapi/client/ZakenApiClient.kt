/*
 * Copyright 2015-2023 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.zakenapi.client

import nl.nlportal.catalogiapi.client.CatalogiApiClient
import nl.nlportal.core.koppeling.KoppelingClient
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.koppeling.ResultPage
import nl.nlportal.core.koppeling.get
import nl.nlportal.core.koppeling.getAllPages
import nl.nlportal.core.koppeling.getPage
import nl.nlportal.core.koppeling.post
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.util.requireConfigured
import nl.nlportal.zakenapi.client.request.ZaakInformatieobjecten
import nl.nlportal.zakenapi.client.request.ZaakObjecten
import nl.nlportal.zakenapi.client.request.ZaakObjectenImpl
import nl.nlportal.zakenapi.client.request.ZaakResultaten
import nl.nlportal.zakenapi.client.request.ZaakResultatenImpl
import nl.nlportal.zakenapi.client.request.ZaakRollen
import nl.nlportal.zakenapi.client.request.ZaakRollenImpl
import nl.nlportal.zakenapi.client.request.ZaakStatussen
import nl.nlportal.zakenapi.client.request.ZaakStatussenImpl
import nl.nlportal.zakenapi.client.request.ZaakSubStatussen
import nl.nlportal.zakenapi.client.request.ZaakSubStatussenImpl
import nl.nlportal.zakenapi.client.request.Zaken
import nl.nlportal.zakenapi.client.request.ZakenImpl
import nl.nlportal.zakenapi.client.request.ZakenInformatieobjectenImpl
import nl.nlportal.zakenapi.client.request.Zoeken
import nl.nlportal.zakenapi.client.request.ZoekenImpl
import java.util.UUID

/**
 * De Zaken API van één zaakbron van de huidige tenant. De bron (URL en authenticatie) komt per aanroep uit het [KoppelingRegister]
 * onder de koppelingsnaam van die bron en de modulegegevens uit het tenantbestand ([ZaakBronConfiguratie]); beide volgen de tenant uit
 * de context, dus een aanroep gaat nooit naar de bron van een andere tenant of een andere bron. Er wordt niets per tenant bewaard.
 *
 * @property sleutel de sleutel van de bron in `modules.zaken.bronnen`; een sleutel die de tenant niet kent weigert elke aanroep.
 */
class ZakenApiClient(
    private val register: KoppelingRegister,
    private val directory: TenantDirectory,
    private val catalogi: CatalogiApiClient,
    val sleutel: String,
) {
    private suspend fun zakenConfiguratie(): ZakenConfiguratie = directory.module()

    /** De modulegegevens van deze bron bij de huidige tenant. */
    suspend fun configuratie(): ZaakBronConfiguratie = zakenConfiguratie().bron(sleutel).requireConfigured(MODULE, "bron `$sleutel`")

    /** Of deze bron de hoofdbron van de huidige tenant is: de bron voor een verwijzing zonder bron en voor `Bereik.zaaktypen`. */
    suspend fun isHoofdbron(): Boolean = zakenConfiguratie().hoofdbronSleutel() == sleutel

    /** De Catalogi API van deze bron. */
    suspend fun catalogiApi(): CatalogiApiClient {
        val configuratie = configuratie()
        return catalogi.voorKoppeling(configuratie.koppelingen.catalogi, ZgwVersieMatrix.apiVersieControle(configuratie.zgwVersie, ZgwComponent.ZTC))
    }

    /** De URL van een zaak in de Zaken API van de huidige tenant, voor een filter in een volgende aanroep. */
    suspend fun getZaakUrl(zaakId: UUID): String = koppeling().url("$ZAKEN_PAD/zaken/$zaakId")

    /** De URL van een zaaktype in de Catalogi API van de huidige tenant, voor een filterwaarde (`zaaktype__in`, `zaaktype__not_in`). */
    suspend fun getZaakTypeUrl(zaakTypeId: UUID): String = catalogiApi().zaaktypeUrl(zaakTypeId)

    suspend inline fun <reified T : Any> haal(
        pad: String,
        query: Map<String, List<String>> = emptyMap(),
    ): T = uitvoeren { it.get<T>(pad, query, CRS_HEADERS) }

    suspend inline fun <reified T : Any> haalPagina(
        pad: String,
        query: Map<String, List<String>> = emptyMap(),
    ): ResultPage<T> = uitvoeren { it.getPage<T>(pad, query, CRS_HEADERS) }

    /**
     * Een resource op zijn volledige URL, zoals het antwoord van de bron die noemt. De URL moet onder de basis-URL van de koppeling
     * van deze bron vallen (host-binding): een URL naar een andere host wordt geweigerd zonder aanroep en zonder token (ZB-Z3).
     */
    suspend inline fun <reified T : Any> haalVanUrl(url: String): T = uitvoeren { it.get<T>(url, emptyMap(), CRS_HEADERS) }

    /** Alle pagina's; de volgende pagina wordt alleen gevolgd onder de basis-URL van de koppeling. */
    suspend inline fun <reified T : Any> haalAlles(
        pad: String,
        query: Map<String, List<String>> = emptyMap(),
    ): List<T> = uitvoeren { it.getAllPages<T>(pad, query, CRS_HEADERS) }

    suspend inline fun <reified T : Any> zoek(
        pad: String,
        body: Any,
        query: Map<String, List<String>> = emptyMap(),
    ): ResultPage<T> = uitvoeren { it.post<Any, ResultPage<T>>(pad, body, CRS_HEADERS + JSON_HEADERS, query) }

    /**
     * Alle pagina's van een zoekvraag (POST): [haal] krijgt het paginanummer (vanaf 1) en haalt die pagina op via deze client, dus
     * per pagina via de koppeling van de huidige tenant. De pager van core telt en begrenst; een lijst die niet volledig is wordt een
     * [KoppelingException] van soort PAGINA_LIMIET, nooit een stil kortere lijst.
     */
    suspend fun <T : Any> zoekAllePaginas(haal: suspend (nummer: Int) -> ResultPage<T>): List<T> = uitvoeren { it.volledigOfFout(it.pagesTotGrens { nummer, _ -> haal(nummer) }) }

    /**
     * Pagina's van een zoekvraag (POST) tot [aantal] items zijn gelezen of de bron geen volgende pagina meer heeft: [haal] krijgt het
     * paginanummer (vanaf 1). Past het niet binnen de paginagrens van core, dan volgt een [KoppelingException] van soort PAGINA_LIMIET,
     * nooit een stil kortere lijst.
     */
    suspend fun <T : Any> zoekTotAantal(
        aantal: Int,
        haal: suspend (nummer: Int) -> ResultPage<T>,
    ): List<T> = uitvoeren { it.pagesTotAantal(aantal, haal) }

    /**
     * Voert [aanroep] uit op de koppeling van de huidige tenant. De modulestatus legt core vast (KoppelingClient en KoppelingRegister).
     * Elke bronfout is een [KoppelingException]. Een aanroeper die een 404 als "niet gevonden" wil, gebruikt `nietGevondenAlsNull`; een 401 of 403
     * van de bron (soort TOEGANG_GEWEIGERD) is voor de inwoner KOPPELING_FOUT en nooit een sessiefout (ADR 0030, besluit 5 en 6).
     */
    @PublishedApi
    internal suspend fun <T> uitvoeren(aanroep: suspend (KoppelingClient) -> T): T = aanroep(koppeling())

    // De client wordt per aanroep opgehaald en nooit bewaard: hij hoort bij één tenant.
    private suspend fun koppeling(): KoppelingClient {
        val configuratie = configuratie()
        val koppeling = register.current(MODULE, configuratie.koppelingen.zaken)
        return koppeling.metApiVersie(ZgwVersieMatrix.apiVersieControle(configuratie.zgwVersie, ZgwComponent.ZRC))
    }

    fun zaken(): Zaken = ZakenImpl(this)

    fun zoeken(): Zoeken = ZoekenImpl(this)

    fun zaakRollen(): ZaakRollen = ZaakRollenImpl(this)

    fun zaakObjecten(): ZaakObjecten = ZaakObjectenImpl(this)

    fun zaakInformatieobjecten(): ZaakInformatieobjecten = ZakenInformatieobjectenImpl(this)

    fun zaakStatussen(): ZaakStatussen = ZaakStatussenImpl(this)

    fun zaakResultaten(): ZaakResultaten = ZaakResultatenImpl(this)

    fun zaakSubStatussen(): ZaakSubStatussen = ZaakSubStatussenImpl(this)

    suspend fun useNnpKvkQueryIdentificators(): Boolean = configuratie().nnpKvkQueryIdentificatoren

    companion object {
        /**
         * De modulenaam waaronder de koppelingen van zaakbronnen hun status vastleggen (`ModuleFlag.bronnen`). De koppeling zelf heet zoals
         * de bron die kiest (`modules.zaken.bronnen[].koppelingen.zaken`).
         */
        const val MODULE = "zakenapi"

        /** Wat de Zaken API vraagt voor de coördinaten van geometrie; stond voorheen als standaardheader op de client. */
        @PublishedApi
        internal val CRS_HEADERS = mapOf("Accept-Crs" to "EPSG:4326", "Content-Crs" to "EPSG:4326")

        /** Een zoekvraag is JSON; zonder deze header stuurt een formuliermap een formulier. */
        @PublishedApi
        internal val JSON_HEADERS = mapOf("Content-Type" to "application/json", "Accept" to "application/json")

        const val ZAKEN_PAD = "/zaken/api/v1"
    }
}