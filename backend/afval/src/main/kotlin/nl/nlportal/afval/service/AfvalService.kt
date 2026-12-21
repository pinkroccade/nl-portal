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
package nl.nlportal.afval.service

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.reactor.awaitSingleOrNull
import nl.nlportal.afval.client.Adresvelden
import nl.nlportal.afval.client.DiftarAdres
import nl.nlportal.afval.client.DiftarClient
import nl.nlportal.afval.client.DiftarPeriode
import nl.nlportal.afval.client.DiftarUitkomst
import nl.nlportal.afval.client.Lediging
import nl.nlportal.afval.client.Storting
import nl.nlportal.afval.client.Verblijfsobject
import nl.nlportal.core.featureflag.FeatureContextFactory
import nl.nlportal.core.featureflag.FeatureFlag
import nl.nlportal.core.featureflag.FeatureGate
import nl.nlportal.core.featureflag.ToggleType
import nl.nlportal.core.tenancy.Inlogmiddel
import nl.nlportal.core.tenancy.TenantContext
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.haalcentraalbrp.service.AanvangAdreshouding
import nl.nlportal.haalcentraalbrp.service.HaalCentraalBrpService
import nl.nlportal.haalcentraalbrp.service.Woonadres
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.domain.Vertegenwoordigde
import java.time.Clock
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.Year
import java.time.ZoneId

/**
 * De AfvalService (ticket #930): het Afvalverbruik van het eigen woonadres van de ingelogde burger. De Diftar-API controleert
 * zelf niet voor wie zij antwoordt; deze service is de enige controle. Daarom nemen de publieke functies alleen de
 * [PortalAuthentication] (en het belastingjaar) aan: het adres komt altijd uit de BRP-verblijfplaats van de ingelogde burger,
 * in hetzelfde request, en nooit uit een parameter.
 *
 * De service bewaart niets tussen aanroepen: geen cache en geen BRP- of Diftar-gegevens in een veld. Ze logt alleen drie
 * waarschuwingen over een afwijking (een niet te evalueren toggle, een paginalimiet van Diftar, een gemeente die niet de gemeente van de tenant is), met hooguit de
 * klassenaam van de fout: het adres, het BSN en de inschrijfdatum zijn persoonsgegeven.
 */
class AfvalService(
    private val brp: HaalCentraalBrpService,
    private val diftar: DiftarClient,
    private val featureGate: FeatureGate,
    private val featureContextFactory: FeatureContextFactory,
    private val tenantDirectory: TenantDirectory,
    private val clock: Clock = Clock.system(AMSTERDAM),
) {
    /** Het Afvalverbruik van het eigen woonadres in [belastingjaar], voor zover dat binnen het toegestane bereik ligt. */
    suspend fun afvalVerbruik(
        authentication: PortalAuthentication,
        belastingjaar: Int,
    ): AfvalVerbruik {
        val bereik = bereik(authentication)
        if (belastingjaar !in bereik.eerste..bereik.laatste) {
            throw AfvalException(AfvalFout.PERIODE_ONGELDIG)
        }
        val periode = DiftarPeriode(maxOf(LocalDate.of(belastingjaar, 1, 1), bereik.inschrijfdatum.datum), LocalDate.of(belastingjaar, 12, 31))
        val adres = diftarAdres(bereik.woonadres)
        val (ledigingen, stortingen) = haal(adres, periode)
        return AfvalVerbruik(
            adres = bereik.woonadres.naarAfvalAdres(),
            belastingjaar = belastingjaar,
            ledigingen = ledigingen.items().filter { inPeriode(it.datumTijd, periode) },
            stortingen = stortingen.items().filter { inPeriode(it.datumTijd, periode) },
            inschrijfdatum = bereik.inschrijfdatum.datum,
            inschrijfdatumNauwkeurigheid = bereik.inschrijfdatum.nauwkeurigheid,
            inschrijfdatumOnvolledig = bereik.inschrijfdatum.afgerond && periode.vanaf == bereik.inschrijfdatum.datum,
        )
    }

    /** De belastingjaren waarover Afvalverbruik beschikbaar is: dit jaar en de twee jaar ervoor, maar niet vóór de inschrijfdatum. */
    suspend fun belastingjaren(authentication: PortalAuthentication): AfvalBelastingjaren {
        val bereik = bereik(authentication)
        return AfvalBelastingjaren(bereik.eerste, bereik.laatste)
    }

    /** De weigeringen die aan het woonadres voorafgaan, en daarna het woonadres en het bereik; gooit [AfvalException] bij elke weigering. */
    private suspend fun bereik(authentication: PortalAuthentication): Bereik {
        val identiteit = authentication.identiteit
        if (identiteit.vertegenwoordigde !is Vertegenwoordigde.Burger) {
            throw AfvalException(AfvalFout.ALLEEN_VOOR_BURGER)
        }
        // Fail closed: alleen een inlogmiddel zonder machtiging en zeker geen machtigingsbereik is "voor zichzelf".
        if (identiteit.gebruiker.inlogmiddel !in VOOR_ZICHZELF_INLOGMIDDELEN || identiteit.machtigingsbereikUuids != null) {
            throw AfvalException(AfvalFout.NIET_BIJ_MACHTIGING)
        }
        val woonadres = brp.getWoonadres(authentication) ?: throw AfvalException(AfvalFout.GEEN_ADRES)
        controleerGemeente(woonadres)
        val inschrijfdatum = inschrijfdatum(woonadres.aanvangAdreshouding)
        val huidigJaar = Year.now(clock).value
        val eerste = maxOf(huidigJaar - AFGELOPEN_JAREN, inschrijfdatum.datum.year)
        // Een inschrijving in een later jaar laat geen enkel belastingjaar over.
        if (eerste > huidigJaar) {
            throw AfvalException(AfvalFout.PERIODE_ONGELDIG)
        }
        return Bereik(woonadres, inschrijfdatum, eerste = eerste, laatste = huidigJaar)
    }

    /**
     * Doelbinding (#1042): alleen een burger ingeschreven in de gemeente van de tenant krijgt een aanvraag naar Diftar. De gemeente van inschrijving
     * uit de BRP moet gelijk zijn aan de gemeentecode van de tenant; ontbreekt een van beide, dan is het antwoord ook een weigering
     * (fail-closed). De weigering is [AfvalFout.GEEN_ADRES]; de logregel noemt geen BSN, postcode of gemeentecode.
     */
    private suspend fun controleerGemeente(woonadres: Woonadres) {
        val gemeentecode = tenantDirectory.forOin(TenantContext.current())?.gemeentecode
        if (gemeentecode == null || woonadres.gemeenteVanInschrijving != gemeentecode) {
            logger.warn { "Afval geweigerd: de gemeente van inschrijving is niet bekend of is niet de gemeente van de tenant" }
            throw AfvalException(AfvalFout.GEEN_ADRES)
        }
    }

    /**
     * De inschrijfdatum uit de aanvang adreshouding, met de nauwkeurigheid waarop de BRP haar kende. Een onvolledige datum wordt
     * naar het einde van de periode afgerond (de laatste dag van de maand, 31 december van het jaar) en nooit naar beneden:
     * eerder mag het verbruik niet beginnen.
     */
    private fun inschrijfdatum(aanvang: AanvangAdreshouding): Inschrijfdatum =
        when (aanvang) {
            is AanvangAdreshouding.Datum -> Inschrijfdatum(aanvang.datum, Nauwkeurigheid.DAG, afgerond = false)
            is AanvangAdreshouding.JaarMaand -> Inschrijfdatum(aanvang.jaarMaand.atEndOfMonth(), Nauwkeurigheid.MAAND, afgerond = true)
            is AanvangAdreshouding.Jaar -> Inschrijfdatum(LocalDate.of(aanvang.jaar.value, 12, 31), Nauwkeurigheid.JAAR, afgerond = true)
            AanvangAdreshouding.Onbekend -> throw AfvalException(AfvalFout.INSCHRIJFDATUM_ONTBREEKT)
        }

    /**
     * Het adres van de Diftar-aanvraag: naar de toggle `ops.afval.zoeken-op-verblijfsobject` de adresvelden van het woonadres,
     * of alleen de identificatie van het verblijfsobject, nooit beide. De toggle wordt één keer per aanroep geëvalueerd met de
     * context van de tenant van het request; kan zij niet worden geëvalueerd, dan staat zij uit.
     */
    private suspend fun diftarAdres(woonadres: Woonadres): DiftarAdres {
        if (!zoekOpVerblijfsobject()) {
            return Adresvelden(woonadres.postcode, woonadres.huisnummer, woonadres.huisletter, woonadres.huisnummertoevoeging)
        }
        val identificatie = woonadres.verblijfsobjectIdentificatie?.takeIf { it.isNotBlank() } ?: throw AfvalException(AfvalFout.GEEN_ADRES)
        return Verblijfsobject(identificatie)
    }

    private suspend fun zoekOpVerblijfsobject(): Boolean =
        try {
            val context = featureContextFactory.current().awaitSingleOrNull() ?: return false
            featureGate.isEnabled(ZOEK_OP_VERBLIJFSOBJECT, context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Alleen de klassenaam: de foutmelding kan een adres of tenantgegeven bevatten. Fail-to-off blijft het gedrag.
            logger.warn { "Toggle ops.afval.zoeken-op-verblijfsobject niet te evalueren (${e::class.simpleName}); zoekt op adresvelden" }
            false
        }

    /** Haalt de ledigingen en de stortingen; faalt er één, dan faalt het geheel. Een paginalimiet van Diftar is een ongeldig belastingjaar. */
    private suspend fun haal(
        adres: DiftarAdres,
        periode: DiftarPeriode,
    ): Pair<DiftarUitkomst<Lediging>, DiftarUitkomst<Storting>> =
        coroutineScope {
            val ledigingen = async { diftar.ledigingen(adres, periode) }
            val stortingen = async { diftar.stortingen(adres, periode) }
            ledigingen.await() to stortingen.await()
        }

    /** De items van een gevonden adres; een adres dat Diftar niet kent en een afgekapte lijst zijn een weigering, nooit een lege of kortere lijst. */
    private fun <T> DiftarUitkomst<T>.items(): List<T> =
        when (this) {
            DiftarUitkomst.AdresOnbekend -> {
                throw AfvalException(AfvalFout.ADRES_ONBEKEND)
            }

            is DiftarUitkomst.Gevonden -> {
                items
            }

            DiftarUitkomst.Afgekapt -> {
                // De foutcode PERIODE_ONGELDIG verbergt deze bronafwijking voor de burger; de beheerder ziet haar hier (geen persoonsgegevens).
                logger.warn { "Diftar gaf meer pagina's dan de limiet; gemeld als PERIODE_ONGELDIG" }
                throw AfvalException(AfvalFout.PERIODE_ONGELDIG)
            }
        }

    /** `true` als [datumTijd] in Europe/Amsterdam op een dag in [periode] valt. */
    private fun inPeriode(
        datumTijd: OffsetDateTime,
        periode: DiftarPeriode,
    ): Boolean {
        val dag = datumTijd.atZoneSameInstant(AMSTERDAM).toLocalDate()
        return !dag.isBefore(periode.vanaf) && !dag.isAfter(periode.totEnMet)
    }

    /** Het eigen adres zoals de burger het ziet; de enige plek waar een [Woonadres] naar een [AfvalAdres] wordt gekopieerd. */
    private fun Woonadres.naarAfvalAdres(): AfvalAdres = AfvalAdres(straat, huisnummer, huisletter, huisnummertoevoeging, postcode, woonplaats)

    /** Het adres en de inschrijfdatum van de ingelogde burger, met het bereik van de belastingjaren; alleen binnen één aanroep. */
    private class Bereik(
        val woonadres: Woonadres,
        val inschrijfdatum: Inschrijfdatum,
        val eerste: Int,
        val laatste: Int,
    )

    /**
     * De inschrijfdatum zoals de service haar gebruikt, met de [nauwkeurigheid] waarop de BRP haar kende; [afgerond] is `true` als
     * de BRP haar alleen bij benadering kende.
     */
    private class Inschrijfdatum(
        val datum: LocalDate,
        val nauwkeurigheid: Nauwkeurigheid,
        val afgerond: Boolean,
    )

    companion object {
        private val logger = KotlinLogging.logger {}

        private val AMSTERDAM: ZoneId = ZoneId.of("Europe/Amsterdam")

        /** Het aantal jaren vóór het huidige jaar waarover Afvalverbruik nog beschikbaar is. */
        private const val AFGELOPEN_JAREN = 2

        /** De toggle waarmee de Diftar-aanvraag het verblijfsobject zoekt in plaats van de adresvelden (standaard uit). */
        private val ZOEK_OP_VERBLIJFSOBJECT = FeatureFlag("ops.afval.zoeken-op-verblijfsobject", ToggleType.OPS)

        /** Toelatingslijst: alleen deze inlogmiddelen, zonder machtigingsbereik, zijn een burger die voor zichzelf handelt. */
        private val VOOR_ZICHZELF_INLOGMIDDELEN: Set<Inlogmiddel> = setOf(Inlogmiddel.DIGID, Inlogmiddel.YIVI, Inlogmiddel.GEBRUIKERSNAAM)
    }
}