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

import java.util.UUID
import nl.nlportal.core.util.ZgwUrls.extractId
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.zakenapi.client.ZakenApiClient
import nl.nlportal.zakenapi.client.request.SearchZaken
import nl.nlportal.zakenapi.domain.Zaak
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException

/**
 * De ene plek die beslist of een inwoner of bedrijf een zaak mag zien: voor de lijst, het detail en de documentdownload.
 *
 * Het bereik is een doorsnede: het machtigingsbereik en de gevraagde zaaktypen beperken elkaar, ze vervangen elkaar nooit. Een
 * lege doorsnede geeft geen zaken. De rolcontrole (initiator, identiteit, KvK-vlag van de tenant) is voor alle paden gelijk.
 * Een weigering noemt geen BSN of KvK-nummer en zegt niets over de zaak zelf.
 */
internal class ZaakToegang(
    private val zakenApiClient: ZakenApiClient,
    private val machtigingsbereik: Machtigingsbereik,
) {
    /**
     * Het zoekverzoek voor de zaken van [authentication], of `null` als niets toegestaan is. [gevraagdeZaaktypen] is `null` zonder
     * zaaktypefilter; een lege verzameling vraagt om niets en geeft dus `null`.
     */
    suspend fun lijst(
        authentication: PortalAuthentication,
        gevraagdeZaaktypen: Collection<UUID>? = null,
    ): SearchZaken? {
        val toegestaan = doorsnede(machtigingsbereik.voor(authentication).zaaktypen, gevraagdeZaaktypen)
        if (toegestaan != null && toegestaan.isEmpty()) {
            return null
        }

        val request =
            zakenApiClient
                .zoeken()
                .search()
                .withAuthentication(authentication)
                .withRolOmschrijvingGeneriek()
        toegestaan?.let { request.ofZaakTypes(it.toList()) }
        val uitgesloten = zakenApiClient.configuratie().uitgeslotenZaaktypeIds()
        if (uitgesloten.isNotEmpty()) {
            request.notInZaakTypes(uitgesloten)
        }
        return request
    }

    /** Een zaaktype-URL zonder herkenbare UUID geldt als uitgesloten: bij twijfel niet tonen. */
    fun isUitgesloten(
        zaaktypeUrl: String,
        uitgesloten: List<UUID>,
    ): Boolean = runCatching { extractId(zaaktypeUrl) }.map { it in uitgesloten }.getOrDefault(true)

    /** Waar als [authentication] een rol als initiator heeft bij de zaak. Gebruikt door detail en download. */
    suspend fun heeftRol(
        zaakId: UUID,
        authentication: PortalAuthentication,
    ): Boolean =
        zakenApiClient
            .zaakRollen()
            .search()
            .forZaak(zaakId)
            .withAuthentication(authentication)
            .withOmschrijvingGeneriek()
            .retrieveAll()
            .isNotEmpty()

    /** De zaak met alle toegangscontroles voor het detail: eerst de rol (401), dan zaaktype en bereik (404 of 401). */
    suspend fun zaak(
        zaakId: UUID,
        authentication: PortalAuthentication,
    ): Zaak {
        if (!heeftRol(zaakId, authentication)) {
            throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "Access denied to this zaak")
        }

        return zakenApiClient
            .zaken()
            .get(zaakId)
            .retrieve()
            .also { weiger(it, authentication) }
    }

    /**
     * Een uitgesloten zaaktype geeft 404, net als de Zaken API zelf voor een onbekende resource (zie `ZakenApiClient`); een zaaktype
     * buiten het machtigingsbereik 401. De controle op de rol gaat hieraan vooraf en verraadt niets over de zaak.
     */
    suspend fun weiger(
        zaak: Zaak,
        authentication: PortalAuthentication,
    ) {
        val uitgesloten = zakenApiClient.configuratie().uitgeslotenZaaktypeIds()
        if (uitgesloten.isNotEmpty() && isUitgesloten(zaak.zaaktype, uitgesloten)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND)
        }

        if (!machtigingsbereik.voor(authentication).staatToeZaaktype(extractId(zaak.zaaktype))) {
            throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "Access denied to this zaak")
        }
    }

    /** `null` is onbeperkt. Anders de doorsnede: wat beide toestaan; een kant die `null` is, beperkt niet. */
    private fun doorsnede(
        bereik: Set<UUID>?,
        gevraagd: Collection<UUID>?,
    ): Set<UUID>? =
        when {
            bereik == null -> gevraagd?.toSet()
            gevraagd == null -> bereik
            else -> bereik.intersect(gevraagd.toSet())
        }
}