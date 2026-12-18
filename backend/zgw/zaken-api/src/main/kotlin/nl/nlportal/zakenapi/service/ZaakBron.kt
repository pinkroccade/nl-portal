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
import nl.nlportal.documentenapi.domain.Document
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.zakenapi.client.ZaakBronConfiguratie
import nl.nlportal.zakenapi.domain.BronSleutel
import nl.nlportal.zakenapi.domain.Zaak
import nl.nlportal.zakenapi.domain.ZaakDetails
import nl.nlportal.zakenapi.domain.ZaakPage
import nl.nlportal.zakenapi.domain.ZaakResultaat
import nl.nlportal.zakenapi.domain.ZaakStatus
import nl.nlportal.zakenapi.domain.ZaakSubStatus
import org.springframework.core.io.buffer.DataBuffer
import java.util.UUID

/**
 * Wat een zakenscherm van één zaakbron (een ZGW-zaaksysteem van de gemeente) leest: de lijst, het detail, de documenten en de
 * catalogusgegevens, alleen lezen. Elke aanroep gaat naar de koppelingen van déze bron en nooit naar die van een andere (ZB-O1, ZB-O2),
 * en elke zaak, status en resultaat die terugkomt draagt de sleutel van de bron ([Zaak.bron]) zodat een vervolgresolver bij dezelfde
 * bron uitkomt (ZB-Z3). Een instantie bedient de tenant uit de coroutinecontext; er wordt niets per tenant bewaard.
 *
 * De toegangsbeslissing zit in de bron ([ZaakToegang]): de identiteit komt alleen als [PortalAuthentication], nooit als BSN of KvK
 * (ZB-Z1). Een weigering is een `GeenToegangException`; een bronfout is een `KoppelingException` en wordt hier nooit gevangen.
 *
 * Alle bronnen zijn voor nu een ZGW-bron ([ZgwZaakBron]); een tweede soort bron krijgt pas een eigen implementatie als het echt nodig
 * is (ZGW-versies verschillen in de lezer, niet in de seam).
 */
interface ZaakBron {
    /** De sleutel van de bron in `modules.zaken.bronnen`. */
    val sleutel: BronSleutel

    /** De gegevens van de bron bij de huidige tenant: label, ZGW-versie, deadline. */
    suspend fun configuratie(): ZaakBronConfiguratie

    /** Of dit de bron is voor een verwijzing zonder bron en voor `Bereik.zaaktypen`. */
    suspend fun isHoofdbron(): Boolean

    /** Een pagina zaken van de gebruiker uit deze bron; zonder toegestaan zaaktype een lege pagina zonder aanroep naar de bron (ZB-M4). */
    suspend fun zaken(
        authentication: PortalAuthentication,
        vraag: ZaakVraag = ZaakVraag(),
    ): ZaakPage

    /**
     * De eerste [aantal] zaken van de gebruiker uit deze bron, op startdatum aflopend, met het totaal dat de bron kent: de bouwsteen van de
     * samengestelde lijst (`page × pageSize` per bron). De bron krijgt geen `pageSize` mee (de ZGW-standaard kent alleen `page`); de
     * volgende pagina's volgen uit het paginanummer tot er genoeg zijn. De sortering wordt aan de bron gevraagd en hier nogmaals bepaald:
     * een bron die `ordering` negeert, geeft dan een onjuiste volgorde alleen als hij meer zaken heeft dan [aantal]. Een bron die meer
     * pagina's nodig heeft dan de paginagrens toelaat geeft een `KoppelingException` (soort PAGINA_LIMIET), geen kortere selectie (P-17).
     * Zonder toegestaan zaaktype een lege selectie zonder aanroep naar de bron (ZB-M4).
     */
    suspend fun zakenTot(
        authentication: PortalAuthentication,
        vraag: ZaakVraag,
        aantal: Int,
    ): ZaakSelectie

    /**
     * Alle zaken die [zaken] met deze filters pagina voor pagina zou geven, voor een aanroeper die een volledige lijst nodig heeft.
     * Heeft de bron er meer dan de paginagrens toelaat, dan volgt een `KoppelingException` (soort PAGINA_LIMIET), geen kortere lijst (P-17).
     */
    suspend fun alleZaken(
        authentication: PortalAuthentication,
        isOpen: Boolean? = null,
        zaakTypeUUIDs: List<UUID>? = null,
    ): List<Zaak>

    /** De zaak voor het detail; een weigering is een `GeenToegangException`, dezelfde voor elk geval waarin de gebruiker hem niet mag zien. */
    suspend fun zaak(
        uuid: UUID,
        authentication: PortalAuthentication,
    ): Zaak

    suspend fun status(statusUrl: String): ZaakStatus

    suspend fun statusGeschiedenis(zaakId: UUID): List<ZaakStatus>

    /** Een bronfout bereikt de gebruiker als melding, nooit als lege lijst: een stille lege lijst zou volledigheid suggereren (P-17). */
    suspend fun subStatussen(
        zaakUrl: String,
        statusUrl: String,
    ): List<ZaakSubStatus>

    suspend fun documenten(zaakUrl: String): List<Document>

    /** De inhoud van een zaakdocument na dezelfde toegangsbeslissing als de zaak; `(null, null)` als de bron het document niet kent. */
    suspend fun documentInhoud(
        zaakDocumentId: String,
        authentication: PortalAuthentication,
    ): Pair<Document?, Flow<DataBuffer>?>

    suspend fun resultaat(resultaatUrl: String): ZaakResultaat

    /** De portaalgegevens bij een zaak; alleen de hoofdbron kent ze (de Objecten API is er één per tenant), een leesbron geeft er geen. */
    suspend fun details(zaakUrl: String): ZaakDetails

    suspend fun zaaktype(zaaktypeUrl: String): ZaakType

    suspend fun statustypen(zaaktypeUrl: String): List<StatusType>

    suspend fun statustype(statustypeUrl: String): ZaakStatusType

    suspend fun resultaattype(resultaattypeUrl: String): ResultaatType
}

/**
 * De eerste zaken van één bron en het aantal zaken dat de bron voor deze vraag kent (na het bereik). Is de bron uitgeput (hij gaf
 * minder dan gevraagd, of zijn `count` is niet groter dan wat gelezen is), dan is [totaal] exact en zijn [zaken] alles. Anders telt
 * [totaal] ook wat niet in [zaken] staat en is het een bovengrens: het bereikfilter haalt alleen weg wat op gelezen pagina's staat.
 *
 * @property volgordeNegeerd de bron is niet uitgeput én gaf pagina's die niet aflopend op startdatum staan terwijl dat gevraagd was
 * (de bron negeert `ordering`): [zaken] zijn dan niet de nieuwste en de selectie is niet te gebruiken (P-17). Een uitgeputte bron
 * sorteert de lijst zelf en telt dus nooit als negerend, ook niet zonder `count`.
 * @property onbewezen de bron is niet uitgeput en geeft geen bruikbare `count` (minder dan gelezen, bijvoorbeeld weggelaten): of er meer
 * zijn dan [zaken] en hoeveel, is onbekend en de lijst meldt dat ze mogelijk onvolledig is.
 */
data class ZaakSelectie(
    val totaal: Int,
    val zaken: List<Zaak>,
    val volgordeNegeerd: Boolean = false,
    val onbewezen: Boolean = false,
)

/**
 * De filters van een zakenlijst; de bereikfilters (machtiging en uitgesloten zaaktypen) komen nooit van de aanroeper maar uit [ZaakToegang].
 * De rol stuurt [ZaakToegang] alleen mee in de zoekvraag aan de bron; het antwoord wordt er niet op getoetst (de bron is autorisator, ZB-Z4).
 */
data class ZaakVraag(
    val page: Int = 1,
    val pageSize: Int? = null,
    val zaakTypeUrl: String? = null,
    val isOpen: Boolean? = null,
    val identificatie: String? = null,
    val omschrijving: String? = null,
    val identificatieContains: String? = null,
    /** Een gevraagd zaaktypefilter (OpenProduct); het wordt met het bereik van de bron doorsneden, nooit eroverheen gelegd (ZB-M3). */
    val zaakTypeUUIDs: List<UUID>? = null,
)