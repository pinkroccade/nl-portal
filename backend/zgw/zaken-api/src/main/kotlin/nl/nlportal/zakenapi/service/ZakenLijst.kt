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

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import nl.nlportal.core.koppeling.BronUitkomst
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingFoutsoort
import nl.nlportal.core.koppeling.bronUitkomst
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.zakenapi.client.ZakenConfiguratie
import nl.nlportal.zakenapi.client.ZakenTenantConfiguratie
import nl.nlportal.zakenapi.domain.OntbrekendeBron
import nl.nlportal.zakenapi.domain.OntbrekendeBronReden
import nl.nlportal.zakenapi.domain.Zaak
import nl.nlportal.zakenapi.domain.ZaakPage
import java.util.Locale
import java.util.UUID

/**
 * De samengestelde zakenlijst van alle bronnen van de tenant (epic #1086, besluit 5 en 7).
 *
 * Elke bron krijgt dezelfde vraag, parallel, met een eigen deadline en de eigen breaker en bulkhead van haar koppelingen (ZB-D1, ZB-D4),
 * en levert de eerste `page × pageSize` zaken op startdatum aflopend ([ZaakBron.zakenTot]). Die selecties worden samengevoegd op
 * startdatum aflopend met een vaste tiebreak en daarvan volgt de gevraagde pagina. `totalElements` is de som van wat de bronnen die
 * antwoordden kennen, begrensd op `maxAantal`, en dus een bovengrens: het bereikfilter haalt alleen weg wat op de gelezen pagina's staat.
 *
 * Een bron die minder gaf dan gevraagd of waarvan `count` niet groter is dan gelezen, is uitgeput: volledig, ongeacht de volgorde. Een
 * bron die mogelijk meer heeft en `ordering` negeert, kan de nieuwste zaken niet betrouwbaar eerst leveren; die bron telt als ontbrekende
 * bron (reden TE_GROOT) in plaats van een stil afgekapte lijst, ook als alle bronnen dat doen (dan een lege pagina). Heeft een bron
 * mogelijk meer en is zijn volgorde aflopend maar zijn `count` onbruikbaar, of komt het totaal boven `maxAantal`, dan staat
 * [ZaakPage.afgekapt] aan. De limieten `maxPaginagrootte` en `maxAantal` komen uit de tenantconfiguratie ([ZakenConfiguratie]); een
 * pagina voorbij `maxAantal` is geen fout maar [ZaakPage.afgekapt].
 *
 * Een bron die faalt (elke [KoppelingException], een deadline) is data, geen fout: ze staat in [ZaakPage.ontbrekendeBronnen] en de rest
 * blijft zichtbaar; een lege lijst met een ontbrekende bron is dus nooit "geen zaken" (ZB-F1). Falen alle bronnen, dan volgt de
 * [KoppelingException] van de eerste (de hoofdbron eerst) en dus het bestaande `KOPPELING_FOUT`-pad. Een fout in de eigen configuratie of
 * tenant is geen bronfout en gaat altijd door. `page`, `pageSize` en hun product zijn begrensd vóór elke aanroep (ZB-D2).
 */
class ZakenLijst(
    private val bronnen: ZaakBronnen,
) {
    suspend fun zaken(
        authentication: PortalAuthentication,
        vraag: ZaakVraag,
        taal: Locale,
    ): ZaakPage {
        val pagina = vraag.page
        val grootte = vraag.pageSize ?: STANDAARD_PAGINAGROOTTE
        val tenant = bronnen.configuratie()
        val maxPaginagrootte = tenant.maxPaginagrootte ?: ZakenTenantConfiguratie.STANDAARD_MAX_PAGINAGROOTTE
        val maxAantal = tenant.maxAantal ?: ZakenTenantConfiguratie.STANDAARD_MAX_AANTAL
        if (pagina < 1 || grootte < 1 || grootte > maxPaginagrootte) {
            throw ZakenException(ZakenFout.PAGINERING_ONGELDIG)
        }
        // Voorbij de limiet is een melding, geen fout: de inwoner hoort dat er meer zaken zijn dan we hier kunnen tonen (P-17). Een pagina
        // die helemaal voorbij de limiet begint, vraagt geen enkele bron (ZB-D2); een pagina die eroverheen loopt toont de rest tot de limiet.
        if ((pagina - 1).toLong() * grootte >= maxAantal) {
            return ZaakPage(number = pagina, size = grootte, content = emptyList(), totalElements = maxAantal, afgekapt = true)
        }
        val aantal = minOf(pagina.toLong() * grootte, maxAantal.toLong()).toInt()

        val uitkomsten =
            coroutineScope {
                bronnen.alle().map { bron -> async { lees(bron, authentication, vraag, aantal, taal) } }.awaitAll()
            }

        val geslaagd = uitkomsten.filterIsInstance<Uitkomst.Gelukt>()
        val mislukt = uitkomsten.filterIsInstance<Uitkomst.Mislukt>()
        val volgordeNegeerd = uitkomsten.filterIsInstance<Uitkomst.VolgordeNegeerd>()
        if (geslaagd.isEmpty() && volgordeNegeerd.isEmpty()) {
            // Alle bronnen faalden: het bestaande pad naar KOPPELING_FOUT met correlatieId, niet een lege pagina.
            throw mislukt.first().fout
        }

        val samengevoegd = geslaagd.flatMap { it.selectie.zaken }.sortedWith(VOLGORDE)
        val totaal = geslaagd.sumOf { it.selectie.totaal.toLong() }
        return ZaakPage(
            number = pagina,
            size = grootte,
            content = samengevoegd.drop((pagina - 1) * grootte).take(grootte),
            // Nooit meer dan de inwoner kan doorbladeren; de rest staat in `afgekapt`.
            totalElements = minOf(totaal, maxAantal.toLong()).toInt(),
            afgekapt = totaal > maxAantal || geslaagd.any { it.selectie.onbewezen },
            // In de volgorde van de bronnen (hoofdbron eerst), zodat de melding niet van de timing afhangt.
            ontbrekendeBronnen = uitkomsten.mapNotNull { it.ontbrekend },
        )
    }

    private suspend fun lees(
        bron: ZaakBron,
        authentication: PortalAuthentication,
        vraag: ZaakVraag,
        aantal: Int,
        taal: Locale,
    ): Uitkomst {
        val configuratie = bron.configuratie()
        val deadline = configuratie.deadline ?: ZakenTenantConfiguratie.STANDAARD_DEADLINE
        return when (val uitkomst = bronUitkomst(bron.sleutel.waarde, deadline) { leesMetZaaktypen(bron, authentication, vraag, aantal) }) {
            is BronUitkomst.Gelukt -> {
                gelukt(bron, uitkomst.waarde, configuratie.labelVoor(taal))
            }

            is BronUitkomst.Mislukt -> {
                val fout = uitkomst.fout
                // Alleen sleutel, soort en correlatieId: geen melding of probleem van de bron (ZB-F2, ZB-O5).
                log.warn { "Zaakbron '${bron.sleutel}': mislukt (${fout.soort}), referentie ${fout.correlatieId}" }
                Uitkomst.Mislukt(fout, OntbrekendeBron(configuratie.labelVoor(taal), fout.correlatieId, reden(fout.soort)))
            }
        }
    }

    private fun gelukt(
        bron: ZaakBron,
        selectie: ZaakSelectie,
        label: String,
    ): Uitkomst {
        if (selectie.volgordeNegeerd) {
            // Geen koppelingsfout: de bron antwoordde gezond, maar kan de nieuwste zaken niet betrouwbaar eerst leveren. Alleen sleutel en referentie in de log.
            val correlatieId = UUID.randomUUID().toString()
            log.warn { "Zaakbron '${bron.sleutel}': volgorde genegeerd door de bron, bron overgeslagen, referentie $correlatieId" }
            return Uitkomst.VolgordeNegeerd(OntbrekendeBron(label, correlatieId, OntbrekendeBronReden.TE_GROOT))
        }
        log.info { "Zaakbron '${bron.sleutel}': gelukt (${selectie.zaken.size} zaken gelezen), referentie ${UUID.randomUUID()}" }
        return Uitkomst.Gelukt(selectie)
    }

    /**
     * De selectie van de bron en de zaaktypen daarvan, binnen dezelfde deadline: `Zaak.zaaktype` is verplicht in het schema, dus een
     * zaaktype dat pas in de veldresolver faalt zou de hele lijst (ook de andere bronnen) laten vervallen en zonder deadline wachten.
     * Faalt de catalogus van een bron, dan is die bron hier een ontbrekende bron. De resolver leest daarna uit de cache.
     */
    private suspend fun leesMetZaaktypen(
        bron: ZaakBron,
        authentication: PortalAuthentication,
        vraag: ZaakVraag,
        aantal: Int,
    ): ZaakSelectie =
        bron.zakenTot(authentication, vraag, aantal).also { selectie ->
            selectie.zaken
                .map { it.zaaktype }
                .distinct()
                .forEach { bron.zaaktype(it) }
        }

    private fun reden(soort: KoppelingFoutsoort): OntbrekendeBronReden =
        when (soort) {
            KoppelingFoutsoort.TIMEOUT -> OntbrekendeBronReden.TE_TRAAG

            KoppelingFoutsoort.TOEGANG_GEWEIGERD, KoppelingFoutsoort.HOST_BINDING -> OntbrekendeBronReden.GEWEIGERD

            KoppelingFoutsoort.PAGINA_LIMIET -> OntbrekendeBronReden.TE_GROOT

            KoppelingFoutsoort.BRON_PROBLEEM,
            KoppelingFoutsoort.BRON_NIET_CONFORM,
            KoppelingFoutsoort.ANTWOORD_ONBRUIKBAAR,
            KoppelingFoutsoort.NETWERK,
            KoppelingFoutsoort.LIMIET,
            KoppelingFoutsoort.CIRCUIT_OPEN,
            -> OntbrekendeBronReden.NIET_BEREIKBAAR
        }

    private sealed interface Uitkomst {
        val ontbrekend: OntbrekendeBron?

        class Gelukt(
            val selectie: ZaakSelectie,
        ) : Uitkomst {
            override val ontbrekend: OntbrekendeBron? = null
        }

        /** De bron antwoordde, maar negeert `ordering` en heeft meer zaken dan de selectie: ze telt als ontbrekende bron, zonder fout. */
        class VolgordeNegeerd(
            override val ontbrekend: OntbrekendeBron,
        ) : Uitkomst

        class Mislukt(
            val fout: KoppelingException,
            override val ontbrekend: OntbrekendeBron,
        ) : Uitkomst
    }

    companion object {
        /** De paginagrootte zonder `pageSize` in de vraag. */
        const val STANDAARD_PAGINAGROOTTE = 20

        private val log = KotlinLogging.logger {}

        /** Nieuwste eerst; bij gelijke startdatum een vaste volgorde, zodat een zaak niet tussen twee pagina's verspringt of dubbel staat. */
        private val VOLGORDE: Comparator<Zaak> =
            compareByDescending<Zaak> { it.startdatum }
                .thenBy { it.identificatie }
                .thenBy { it.bron?.waarde }
                .thenBy { it.uuid }
    }
}