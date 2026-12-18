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
package nl.nlportal.zakenapi.service

import kotlinx.coroutines.flow.Flow
import nl.nlportal.catalogiapi.domain.ResultaatType
import nl.nlportal.catalogiapi.domain.StatusType
import nl.nlportal.catalogiapi.domain.ZaakStatusType
import nl.nlportal.catalogiapi.domain.ZaakType
import nl.nlportal.core.koppeling.ResultPage
import nl.nlportal.core.koppeling.bewustEerstePagina
import nl.nlportal.core.koppeling.gebruikerPagineert
import nl.nlportal.core.koppeling.nietGevondenAlsNull
import nl.nlportal.core.util.ZgwUrls.extractId
import nl.nlportal.documentenapi.client.DocumentenApiClient
import nl.nlportal.documentenapi.domain.Document
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.zakenapi.client.ZaakBronConfiguratie
import nl.nlportal.zakenapi.client.ZakenApiClient
import nl.nlportal.zakenapi.client.ZakenTenantConfiguratie
import nl.nlportal.zakenapi.client.request.SearchZaken
import nl.nlportal.zakenapi.domain.BronGebonden
import nl.nlportal.zakenapi.domain.BronSleutel
import nl.nlportal.zakenapi.domain.Zaak
import nl.nlportal.zakenapi.domain.ZaakDetails
import nl.nlportal.zakenapi.domain.ZaakDetailsObject
import nl.nlportal.zakenapi.domain.ZaakDocument
import nl.nlportal.zakenapi.domain.ZaakPage
import nl.nlportal.zakenapi.domain.ZaakResultaat
import nl.nlportal.zakenapi.domain.ZaakStatus
import nl.nlportal.zakenapi.domain.ZaakSubStatus
import nl.nlportal.zakenapi.domain.ZaakSubStatusDoelgroep
import nl.nlportal.zgw.objectenapi.domain.ObjectsApiObject
import nl.nlportal.zgw.objectenapi.service.ObjectenApiService
import org.springframework.core.io.buffer.DataBuffer
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/**
 * Een ZGW-zaaksysteem als [ZaakBron]: de Zaken, Catalogi en Documenten API van één bron uit `modules.zaken.bronnen`, elk via de
 * eigen koppeling van die bron. De huidige Zaken API is de eerste bron, zonder speciaal geval.
 *
 * Een URL uit een antwoord van de bron wordt nooit vertrouwd: hij wordt op zijn volledige URL opgelost via een koppeling van déze bron
 * (host-binding), nooit op de kale UUID bij een andere bron (ZB-Z3).
 */
class ZgwZaakBron(
    private val zakenApiClient: ZakenApiClient,
    private val documentenApiService: DocumentenApiService,
    private val documentenApiClient: DocumentenApiClient,
    private val objectenApiService: ObjectenApiService,
    private val toegang: ZaakToegang,
    private val cache: CatalogusCache,
) : ZaakBron {
    override val sleutel: BronSleutel get() = BronSleutel(zakenApiClient.sleutel)

    override suspend fun configuratie(): ZaakBronConfiguratie = zakenApiClient.configuratie()

    override suspend fun isHoofdbron(): Boolean = zakenApiClient.isHoofdbron()

    override suspend fun zaken(
        authentication: PortalAuthentication,
        vraag: ZaakVraag,
    ): ZaakPage {
        // Bereik, gevraagde zaaktypen, rol en uitgesloten zaaktypen bepaalt alleen ZaakToegang; een weigering geeft een lege pagina.
        val request =
            toegang.lijst(authentication, vraag.zaakTypeUUIDs)
                ?: return ZaakPage.fromResultPage(vraag.page, vraag.pageSize ?: STANDAARD_PAGINAGROOTTE, ResultPage<Zaak>(count = 0, results = emptyList()))
        request.page(vraag.page)

        vraag.pageSize?.let { request.pageSize(it) }
        request.metFilters(vraag)

        val gefilterd = toegang.filter(request.retrieve(), authentication)
        return ZaakPage.fromResultPage(vraag.page, vraag.pageSize ?: STANDAARD_PAGINAGROOTTE, gefilterd.copy(results = gefilterd.gebruikerPagineert().map { it.stempel() }))
    }

    override suspend fun zakenTot(
        authentication: PortalAuthentication,
        vraag: ZaakVraag,
        aantal: Int,
    ): ZaakSelectie {
        val request = toegang.lijst(authentication, vraag.zaakTypeUUIDs) ?: return ZaakSelectie(0, emptyList())
        request.sorteerOpStartdatumAflopend()
        request.metFilters(vraag)

        var totaal: Int? = null
        var weggefilterd = 0
        var gelezen = 0
        var laatsteStartdatum: LocalDate? = null
        var nogAflopend = true
        val zaken =
            zakenApiClient.zoekTotAantal(aantal) { nummer ->
                val pagina = request.page(nummer).retrieve()
                // De volgorde wordt aan de bron gecontroleerd op wat de bron gaf, vóór het bereikfilter.
                val opgehaald = pagina.gebruikerPagineert()
                opgehaald.forEach {
                    if (laatsteStartdatum?.isBefore(it.startdatum) == true) nogAflopend = false
                    laatsteStartdatum = it.startdatum
                }
                gelezen += opgehaald.size
                val gefilterd = toegang.filter(pagina, authentication)
                totaal = totaal ?: pagina.count
                weggefilterd += pagina.count - gefilterd.count
                gefilterd.copy(results = gefilterd.gebruikerPagineert().map { it.stempel() })
            }
        // Uitgeput: de bron gaf minder dan gevraagd (geen `next` meer) of zijn count is niet groter dan gelezen. Dan is alles gelezen, sorteert de
        // lijst zelf en is het totaal exact, ook zonder count. Alleen een bron die mogelijk meer heeft kan de volgorde of het totaal onjuist maken.
        val telling = totaal ?: 0
        val uitgeput = gelezen < aantal || telling == gelezen
        if (uitgeput) return ZaakSelectie(zaken.size, zaken)
        return ZaakSelectie(
            totaal = (telling - weggefilterd).coerceAtLeast(zaken.size),
            zaken = zaken,
            volgordeNegeerd = !nogAflopend,
            // Niet uitgeput en een count die kleiner is dan gelezen (weggelaten, 0 of onsamenhangend): niet te bewijzen dat dit alles is of hoeveel er zijn.
            onbewezen = telling < gelezen,
        )
    }

    override suspend fun alleZaken(
        authentication: PortalAuthentication,
        isOpen: Boolean?,
        zaakTypeUUIDs: List<UUID>?,
    ): List<Zaak> {
        val request = toegang.lijst(authentication, zaakTypeUUIDs) ?: return emptyList()
        isOpen?.let { request.isOpen(it) }
        val alle = request.retrieveAll()
        return toegang.filter(ResultPage(count = alle.size, results = alle), authentication).gebruikerPagineert().map { it.stempel() }
    }

    override suspend fun zaak(
        uuid: UUID,
        authentication: PortalAuthentication,
    ): Zaak = toegang.zaak(uuid, authentication).stempel()

    override suspend fun status(statusUrl: String): ZaakStatus = zakenApiClient.haalVanUrl<ZaakStatus>(statusUrl).stempel()

    override suspend fun statusGeschiedenis(zaakId: UUID): List<ZaakStatus> =
        zakenApiClient
            .zaakStatussen()
            .search()
            .forZaak(zaakId)
            .retrieveAll()
            .map { it.stempel() }

    /**
     * Een bronfout (`KoppelingException`) gaat door naar de foutafhandelaar en bereikt de gebruiker als melding op het veld
     * `substatussen`; een stille lege lijst zou volledigheid suggereren (P-17). Ontbrekende configuratie of tenant faalt eveneens gesloten.
     */
    override suspend fun subStatussen(
        zaakUrl: String,
        statusUrl: String,
    ): List<ZaakSubStatus> =
        // Alle pagina's (boven de paginagrens volgt een KoppelingException, soort PAGINA_LIMIET) en een fout van de bron is geen 'geen substatussen':
        // de fout (KoppelingException, tenant, configuratie) gaat naar de aanroeper.
        zakenApiClient
            .zaakSubStatussen()
            .search()
            .forZaak(zaakUrl)
            .forStatus(statusUrl)
            .retrieveAll()
            .filterNot { it.doelgroep == ZaakSubStatusDoelgroep.INTERN }
            .sortedBy { it.tijdstip }

    override suspend fun documenten(zaakUrl: String): List<Document> {
        val documents =
            zaakDocumenten(zaakUrl)
                .map { zaakDocument ->
                    controleerDocumentApi(zaakDocument.informatieobject)
                    documentenApiService
                        .getDocument(zaakDocument.informatieobject)
                        .copy(identificatie = zaakDocument.uuid)
                }

        return documentenApiService.filterDocuments(documents)
    }

    override suspend fun documentInhoud(
        zaakDocumentId: String,
        authentication: PortalAuthentication,
    ): Pair<Document?, Flow<DataBuffer>?> {
        // Een document dat de bron niet kent (404) geeft hetzelfde als geen toegang: geen inhoud, de aanroeper weigert.
        val zaakDocument =
            nietGevondenAlsNull {
                zakenApiClient
                    .zaakInformatieobjecten()
                    .get(UUID.fromString(zaakDocumentId))
                    .retrieve()
            } ?: return (null to null)

        // Dezelfde toegangsbeslissing als bij de zaak zelf: geen rol, een uitgesloten of niet-toegestaan zaaktype geeft geen document.
        toegang.zaak(extractId(zaakDocument.zaak), authentication)
        controleerDocumentApi(zaakDocument.informatieobject)
        // Dezelfde witlijsten als de documentlijst: een document daarbuiten geeft hier dezelfde weigering als geen toegang.
        return documentenApiService.getDocumentVoorDownload(zaakDocument.informatieobject) ?: (null to null)
    }

    override suspend fun resultaat(resultaatUrl: String): ZaakResultaat = zakenApiClient.haalVanUrl<ZaakResultaat>(resultaatUrl).stempel()

    override suspend fun details(zaakUrl: String): ZaakDetails {
        if (!isHoofdbron()) return ZaakDetails(zaakUrl, emptyList())
        val zaakId = extractId(zaakUrl)
        val zaakDetailsObjects =
            zakenApiClient
                .zaakObjecten()
                .search()
                .forZaak(zaakId)
                .retrieveAll()
                .filter { it.objectTypeOverige.lowercase(Locale.getDefault()) == "portaalzaakdetails" }
                .map { getObjectApiZaakDetails(it.objectUrl) }
                .flatMap { it.record.data.data }
        return ZaakDetails(zaakUrl, zaakDetailsObjects)
    }

    override suspend fun zaaktype(zaaktypeUrl: String): ZaakType = cache.zaaktype(sleutel.waarde, zaaktypeUrl, cacheTtl()) { zakenApiClient.catalogiApi().getZaakTypeVanUrl(zaaktypeUrl) }

    override suspend fun statustypen(zaaktypeUrl: String): List<StatusType> = cache.statustypen(sleutel.waarde, zaaktypeUrl, cacheTtl()) { zakenApiClient.catalogiApi().getStatusTypes(zaaktypeUrl).sortedBy { it.volgnummer } }

    override suspend fun statustype(statustypeUrl: String): ZaakStatusType = cache.statustype(sleutel.waarde, statustypeUrl, cacheTtl()) { zakenApiClient.catalogiApi().getStatusTypeVanUrl(statustypeUrl) }

    override suspend fun resultaattype(resultaattypeUrl: String): ResultaatType = cache.resultaattype(sleutel.waarde, resultaattypeUrl, cacheTtl()) { zakenApiClient.catalogiApi().getResultaatTypeVanUrl(resultaattypeUrl) }

    private suspend fun cacheTtl() = configuratie().cacheTtl ?: ZakenTenantConfiguratie.STANDAARD_CACHE_TTL

    private suspend fun zaakDocumenten(zaakUrl: String): List<ZaakDocument> =
        zakenApiClient
            .zaakInformatieobjecten()
            .search()
            .forZaak(zaakUrl)
            .retrieve()

    /**
     * Een document-URL uit een antwoord van de bron moet onder de documentenkoppeling van déze bron vallen
     * (`modules.zaken.bronnen[].koppelingen.documenten`); een document op een andere host wordt geweigerd zonder aanroep (ZB-Z7).
     */
    private suspend fun controleerDocumentApi(documentUrl: String) {
        val documenten = configuratie().koppelingen.documenten
        documentenApiClient.documentApiVoorUrl(documentUrl, setOf(documenten))
    }

    // De URL komt uit een antwoord van de Zaken API en wordt dus niet vertrouwd: de Objecten-koppeling volgt alleen URL's onder haar
    // basis-URL (HostBinding) en stuurt haar token nooit naar een andere host.
    private suspend fun getObjectApiZaakDetails(objectUrl: String): ObjectsApiObject<ZaakDetailsObject> =
        objectenApiService.getObjectByUrl<ZaakDetailsObject>(
            url = objectUrl,
        )

    private fun SearchZaken.metFilters(vraag: ZaakVraag) {
        vraag.zaakTypeUrl?.let { ofZaakType(it) }
        vraag.isOpen?.let { isOpen(it) }
        vraag.identificatie?.let { ofIdentificatie(it) }
        vraag.identificatieContains?.let { ofIdenfitifactieContains(it) }
        vraag.omschrijving?.let { ofOmschrijving(it) }
    }

    /** Het enige stempel van de bron (ZB-Z3): alles wat deze bron aflevert en een bron draagt, gaat hier doorheen. */
    private fun <T : BronGebonden<T>> T.stempel(): T = metBron(sleutel)

    private companion object {
        const val STANDAARD_PAGINAGROOTTE = 20
    }
}