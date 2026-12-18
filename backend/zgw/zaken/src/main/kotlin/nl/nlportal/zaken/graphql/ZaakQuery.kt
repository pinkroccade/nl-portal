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
package nl.nlportal.zaken.graphql

import nl.nlportal.core.modulegate.ModuleEndpoint
import nl.nlportal.core.modulegate.ModuleVeld
import java.util.Locale
import java.util.UUID
import nl.nlportal.besluiten.domain.Besluit
import nl.nlportal.besluiten.service.BesluitenService
import nl.nlportal.catalogiapi.domain.ResultaatType
import nl.nlportal.catalogiapi.domain.StatusType
import nl.nlportal.catalogiapi.domain.ZaakStatusType
import nl.nlportal.catalogiapi.domain.ZaakType
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.documentenapi.domain.Document
import nl.nlportal.zakenapi.domain.BronSleutel
import nl.nlportal.zakenapi.domain.Zaak
import nl.nlportal.zakenapi.domain.ZaakBronVerwijzing
import nl.nlportal.zakenapi.domain.ZaakDetails
import nl.nlportal.zakenapi.domain.ZaakPage
import nl.nlportal.zakenapi.domain.ZaakResultaat
import nl.nlportal.zakenapi.domain.ZaakStatus
import nl.nlportal.zakenapi.domain.ZaakSubStatus
import nl.nlportal.zakenapi.service.ZaakBronnen
import nl.nlportal.zakenapi.service.ZaakVraag
import nl.nlportal.zakenapi.service.ZakenLijst
import org.springframework.graphql.data.method.annotation.Argument
import org.springframework.graphql.data.method.annotation.QueryMapping
import org.springframework.graphql.data.method.annotation.SchemaMapping
import org.springframework.stereotype.Controller

@ModuleEndpoint("zaken")
@Controller
open class ZaakQuery(
    val zaakBronnen: ZaakBronnen,
    val besluitenService: BesluitenService,
) {
    private val zakenLijst = ZakenLijst(zaakBronnen)

    @QueryMapping
    open suspend fun getZaken(
        authentication: PortalAuthentication,
        locale: Locale,
        @Argument page: Int? = 1,
        @Argument pageSize: Int? = null,
        @Argument zaakTypeUrl: String? = null,
        @Argument isOpen: Boolean? = null,
        @Argument identificatie: String? = null,
        @Argument omschrijving: String? = null,
        @Argument identificatieContains: String? = null,
    ): ZaakPage =
        // Alle bronnen van de tenant in één lijst; een bron die faalt staat in ontbrekendeBronnen (ZB-F1).
        zakenLijst.zaken(
            authentication = authentication,
            taal = locale,
            vraag =
                ZaakVraag(
                    page = page ?: 1,
                    pageSize = pageSize,
                    zaakTypeUrl = zaakTypeUrl,
                    isOpen = isOpen,
                    identificatie = identificatie,
                    omschrijving = omschrijving,
                    identificatieContains = identificatieContains,
                ),
        )

    @QueryMapping
    open suspend fun getZaak(
        @Argument id: UUID,
        @Argument bron: String? = null,
        authentication: PortalAuthentication,
    ): Zaak =
        // Zonder bron geldt de hoofdbron; een onbekende sleutel weigert zonder aanroep, met dezelfde weigering als geen toegang (ZB-Z2, ZB-F4).
        zaakBronnen.bronOfHoofdbron(bron?.let(::BronSleutel)).zaak(
            uuid = id,
            authentication = authentication,
        )

    /** De bron van de zaak voor de inwoner: de technische sleutel (voor de route) en het label in de taal van de aanvraag, nooit de systeemnaam. */
    @SchemaMapping(typeName = "Zaak", field = "bron")
    suspend fun bron(
        zaak: Zaak,
        locale: Locale,
    ): ZaakBronVerwijzing {
        val bron = zaakBronnen.vanBron(zaak)
        return ZaakBronVerwijzing(bron.sleutel.waarde, bron.configuratie().labelVoor(locale))
    }

    @SchemaMapping(typeName = "Zaak", field = "status")
    suspend fun status(
        zaak: Zaak,
    ): ZaakStatus? = zaak.status?.let { zaakBronnen.vanBron(zaak).status(it) }

    @SchemaMapping(typeName = "Zaak", field = "statusGeschiedenis")
    suspend fun statusGeschiedenis(
        zaak: Zaak,
    ): List<ZaakStatus> = zaakBronnen.vanBron(zaak).statusGeschiedenis(zaak.uuid)

    @SchemaMapping(typeName = "Zaak", field = "documenten")
    suspend fun documenten(
        zaak: Zaak,
    ): List<Document> = zaakBronnen.vanBron(zaak).documenten(zaak.url)

    @SchemaMapping(typeName = "Zaak", field = "statussen")
    suspend fun statussen(
        zaak: Zaak,
    ): List<StatusType> = zaakBronnen.vanBron(zaak).statustypen(zaak.zaaktype)

    @SchemaMapping(typeName = "Zaak", field = "zaaktype")
    suspend fun zaaktype(
        zaak: Zaak,
    ): ZaakType = zaakBronnen.vanBron(zaak).zaaktype(zaak.zaaktype)

    @SchemaMapping(typeName = "Zaak", field = "zaakdetails")
    suspend fun zaakdetails(
        zaak: Zaak,
    ): ZaakDetails = zaakBronnen.vanBron(zaak).details(zaak.url)

    @ModuleVeld("besluiten")
    @SchemaMapping(typeName = "Zaak", field = "besluiten")
    suspend fun besluiten(
        zaak: Zaak,
    ): List<Besluit> =
        // Besluiten zijn optioneel per bron: een bron met een Besluiten-koppeling leest daaruit; de hoofdbron zonder eigen koppeling gebruikt de
        // standaardkoppeling van de module; een leesbron zonder koppeling heeft geen besluiten, en dat is geen fout.
        zaakBronnen.vanBron(zaak).let { bron ->
            val koppeling = bron.configuratie().koppelingen.besluiten
            when {
                koppeling != null -> besluitenService.getBesluiten(zaak = zaak.url, koppeling = koppeling)
                bron.isHoofdbron() -> besluitenService.getBesluiten(zaak = zaak.url)
                else -> emptyList()
            }
        }

    @SchemaMapping(typeName = "Zaak", field = "resultaat")
    suspend fun resultaat(
        zaak: Zaak,
    ): ZaakResultaat? =
        zaak.resultaat?.let {
            zaakBronnen.vanBron(zaak).resultaat(it)
        }

    @SchemaMapping(typeName = "ZaakResultaat", field = "resultaattype")
    suspend fun resultaattype(
        zaakResultaat: ZaakResultaat,
    ): ResultaatType = zaakBronnen.vanBron(zaakResultaat).resultaattype(zaakResultaat.resultaattype)

    @SchemaMapping(typeName = "ZaakStatus", field = "statustype")
    suspend fun statustype(
        zaakStatus: ZaakStatus,
    ): ZaakStatusType = zaakBronnen.vanBron(zaakStatus).statustype(zaakStatus.statustype)

    @SchemaMapping(typeName = "ZaakStatus", field = "substatussen")
    suspend fun substatussen(
        zaakStatus: ZaakStatus,
    ): List<ZaakSubStatus> =
        zaakBronnen.vanBron(zaakStatus).subStatussen(
            zaakUrl = zaakStatus.zaak,
            statusUrl = zaakStatus.url,
        )
}