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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.ResultPage
import nl.nlportal.core.koppeling.bewustEerstePagina
import nl.nlportal.core.koppeling.gebruikerPagineert
import nl.nlportal.core.koppeling.nietGevondenAlsNull
import nl.nlportal.core.util.ZgwUrls.extractId
import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.zakenapi.client.ZaakBronConfiguratie
import nl.nlportal.zakenapi.client.ZakenApiClient
import nl.nlportal.zakenapi.client.request.SearchZaken
import nl.nlportal.zakenapi.domain.Zaak

/** De toegangsbeslissing voor de Zaken API van één zaakbron van de tenant ([ZakenApiClient.sleutel]); zie [ZaakToegang]. */
class StandaardZaakToegang(
    private val zakenApiClient: ZakenApiClient,
    private val machtigingsbereik: Machtigingsbereik,
) : ZaakToegang {
    override suspend fun lijst(
        authentication: PortalAuthentication,
        gevraagdeZaaktypen: Collection<UUID>?,
    ): SearchZaken? {
        val toegestaan = doorsnede(bereik(authentication).zaaktypen, gevraagdeZaaktypen)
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

    // De bron past zaaktype__not_in toe met zaaktype-URL's uit de Catalogi API; heeft de tenant een eigen Catalogi, dan komen die
    // URL's niet overeen. Daarom filteren we ook op zaaktype-UUID, onafhankelijk van de URL-basis.
    override suspend fun filter(
        resultaat: ResultPage<Zaak>,
        authentication: PortalAuthentication,
    ): ResultPage<Zaak> {
        val configuratie = zakenApiClient.configuratie()
        val uitgesloten = configuratie.uitgeslotenZaaktypeIds()
        val bereik = bereik(authentication)
        val pagina = resultaat.gebruikerPagineert()
        val toegestaan =
            pagina.filter {
                !(uitgesloten.isNotEmpty() && isUitgesloten(it.zaaktype, uitgesloten)) &&
                    staatToe(bereik, it.zaaktype) &&
                    komtVanBronorganisatie(it, configuratie.bronorganisatie)
            }
        val metRol = if (rolNafilterActief(configuratie)) toegestaan.filter(rolenVan(toegestaan, authentication)) else toegestaan
        val verwijderd = pagina.size - metRol.size
        if (verwijderd == 0) {
            return resultaat
        }
        return resultaat.copy(count = (resultaat.count - verwijderd).coerceAtLeast(0), results = metRol)
    }

    /**
     * Het rol-nafilter geldt alleen voor een leesbron (ZB-Z4) en staat standaard aan. De hoofdbron vraagt het rolfilter met de bestaande rolquery
     * en wordt hier niet nogmaals bevraagd.
     */
    private suspend fun rolNafilterActief(configuratie: ZaakBronConfiguratie): Boolean = !zakenApiClient.isHoofdbron() && configuratie.rolNafilter

    /**
     * Vraagt de rollen van elke zaak in [zaken] op, een aanvraag per zaak (`GET /rollen?zaak=<url>`, zonder identificatie in de URL, ZB-Z5), met
     * hooguit [GELIJKTIJDIG] tegelijk; de deadline van de bron (`ZakenLijst`) begrenst het geheel. Het resultaat zegt per zaak of de identiteit een
     * passende rol heeft. Een fout of onleesbaar antwoord van de bron (`KoppelingException`) wordt nooit gevangen: de zaak wordt dan nooit getoond en de
     * bron telt als ontbrekende bron, dus onvolledig voor de inwoner (fail-closed).
     */
    private suspend fun rolenVan(
        zaken: List<Zaak>,
        authentication: PortalAuthentication,
    ): (Zaak) -> Boolean {
        val nnp = zakenApiClient.useNnpKvkQueryIdentificators()
        val gelijktijdig = Semaphore(GELIJKTIJDIG)
        val toegestaan =
            coroutineScope {
                zaken
                    .distinctBy { it.uuid }
                    .map { zaak -> async { zaak.uuid to gelijktijdig.withPermit { heeftRol(zaak.uuid, authentication, nnp) } } }
                    .awaitAll()
                    .toMap()
            }
        return { zaak -> toegestaan[zaak.uuid] == true }
    }

    private suspend fun heeftRol(
        zaakId: UUID,
        authentication: PortalAuthentication,
        nnp: Boolean,
    ): Boolean =
        RolControle.dekt(
            zakenApiClient
                .zaakRollen()
                .search()
                .forZaak(zaakId)
                .retrieveAll(),
            authentication,
            nnp,
        )

    override suspend fun zaak(
        zaakId: UUID,
        authentication: PortalAuthentication,
    ): Zaak {
        if (!zakenApiClient.isHoofdbron()) return leesbronZaak(zaakId, authentication)

        // Eerst de rol, dan pas de zaak: de rolcontrole verraadt niets over de zaak.
        val heeftRol =
            zakenApiClient
                .zaakRollen()
                .search()
                .forZaak(zaakId)
                .withAuthentication(authentication)
                .withOmschrijvingGeneriek()
                .retrieveAll()
                .isNotEmpty()
        if (!heeftRol) {
            throw GeenToegangException()
        }

        // Een zaak die de bron niet kent (404) is dezelfde weigering als geen toegang: bestaan of niet bestaan wordt niet verraden.
        val zaak = nietGevondenAlsNull { zakenApiClient.zaken().get(zaakId).retrieve() } ?: throw GeenToegangException()
        return zaak.also { controleerZaaktype(it, authentication) }
    }

    /**
     * Het detail en de download van een leesbron: rol en zaak in één zoekvraag (`POST /zaken/_zoek`) met de identificatie in de body, nooit
     * als queryparameter in een URL naar de bron (ZB-Z5). Het filter is hetzelfde als dat van de lijst: de bron past `uuid__in` en de rol
     * toe, en de zaak moet in het antwoord staan. Een bron die `uuid__in` negeert, geeft hooguit een weigering, nooit een andere zaak. Past de
     * bron het rolfilter niet toe, dan vangt het rol-nafilter dat af (ZB-Z4): de rollen van de zaak worden opgehaald en in de backend vergeleken.
     */
    private suspend fun leesbronZaak(
        zaakId: UUID,
        authentication: PortalAuthentication,
    ): Zaak {
        val zaak =
            zakenApiClient
                .zoeken()
                .search()
                .withAuthentication(authentication)
                .withRolOmschrijvingGeneriek()
                .ofUuids(listOf(zaakId))
                .retrieve()
                .bewustEerstePagina()
                .firstOrNull { it.uuid == zaakId } ?: throw GeenToegangException()
        controleerZaaktype(zaak, authentication)
        if (rolNafilterActief(zakenApiClient.configuratie()) && !heeftRol(zaakId, authentication, zakenApiClient.useNnpKvkQueryIdentificators())) {
            throw GeenToegangException()
        }
        return zaak
    }

    private suspend fun controleerZaaktype(
        zaak: Zaak,
        authentication: PortalAuthentication,
    ) {
        val configuratie = zakenApiClient.configuratie()
        val uitgesloten = configuratie.uitgeslotenZaaktypeIds()
        if (uitgesloten.isNotEmpty() && isUitgesloten(zaak.zaaktype, uitgesloten)) {
            throw GeenToegangException()
        }

        if (!staatToe(bereik(authentication), zaak.zaaktype) || !komtVanBronorganisatie(zaak, configuratie.bronorganisatie)) {
            throw GeenToegangException()
        }
    }

    /** Het bereik van de gebruiker zoals het voor déze bron geldt: de hoofdbron gebruikt `zaaktypen`, een leesbron alleen `zaaktypenPerBron`. */
    private suspend fun bereik(authentication: PortalAuthentication): Bereik = machtigingsbereik.voor(authentication).voorBron(zakenApiClient.sleutel, zakenApiClient.isHoofdbron())

    /** Een zaaktype-URL zonder herkenbare UUID geldt als niet toegestaan: bij twijfel niet tonen. */
    private fun staatToe(
        bereik: Bereik,
        zaaktypeUrl: String,
    ): Boolean = bereik.zaaktypen == null || runCatching { bereik.staatToeZaaktype(extractId(zaaktypeUrl)) }.getOrDefault(false)

    /** Is een bronorganisatie ingesteld, dan telt alleen een zaak die haar noemt: een ontbrekende of andere waarde geeft geen toegang (ZB-Z6). */
    private fun komtVanBronorganisatie(
        zaak: Zaak,
        bronorganisatie: String?,
    ): Boolean = bronorganisatie == null || zaak.bronorganisatie == bronorganisatie

    /** Een zaaktype-URL zonder herkenbare UUID geldt als uitgesloten: bij twijfel niet tonen. */
    private fun isUitgesloten(
        zaaktypeUrl: String,
        uitgesloten: List<UUID>,
    ): Boolean = runCatching { extractId(zaaktypeUrl) }.map { it in uitgesloten }.getOrDefault(true)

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

    private companion object {
        /** Het grootste aantal rolaanvragen tegelijk naar één bron voor één pagina: de bron wordt niet overspoeld. */
        const val GELIJKTIJDIG = 5
    }
}