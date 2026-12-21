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
package nl.nlportal.haalcentraalbrp.service

import io.github.oshai.kotlinlogging.KotlinLogging
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.domain.Vertegenwoordigde
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.koppeling.nietGevondenAlsNull
import nl.nlportal.core.koppeling.post
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.util.ModuleNotConfiguredException
import nl.nlportal.haalcentraalbrp.domain.bewoning.BewoningenApiRequest
import nl.nlportal.haalcentraalbrp.domain.bewoning.BewoningenApiResponse
import nl.nlportal.haalcentraalbrp.domain.brp.AanduidingNaamGebruikBrpNaam
import nl.nlportal.haalcentraalbrp.domain.brp.BrpApiRequest
import nl.nlportal.haalcentraalbrp.domain.brp.BrpApiResponse
import nl.nlportal.haalcentraalbrp.domain.brp.BrpPersoon
import nl.nlportal.haalcentraalbrp.tenant.BrpConfiguratie
import nl.nlportal.haalcentraalbrp.tenant.BrpTenantConfiguratie
import java.time.LocalDate
import java.time.Year
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * Bevraagt de BRP en de bewoningen via de koppelingen van de huidige tenant. De tenant volgt uit de context van het request; de
 * velden en de doelbinding (`modules.brp`) en de bron (`koppelingen`) zijn die van die tenant, nooit van een andere.
 */
class HaalCentraalBrpService(
    private val register: KoppelingRegister,
    private val directory: TenantDirectory,
) {
    suspend fun getPersoon(authentication: PortalAuthentication): BrpPersoon? =
        if (authentication.identiteit.vertegenwoordigde is Vertegenwoordigde.Burger) {
            val configuratie = directory.module<BrpConfiguratie>()
            val brpApiRequest =
                BrpApiRequest(
                    burgerservicenummer = listOf(authentication.identiteit.vertegenwoordigde.identificatie),
                    fields = configuratie.velden,
                )
            register
                .current(BrpTenantConfiguratie.MODULE, BrpTenantConfiguratie.PERSONEN)
                .post<BrpApiRequest, BrpApiResponse>("/personen", brpApiRequest, configuratie.aanvullendeHeaders)
                .personen
                .singleOrNull()
                ?.apply {
                    naam?.officialLastName = determineOfficialLastName(this)
                }
        } else {
            null
        }

    /**
     * Het binnenlandse woonadres ([Woonadres]) van de vertegenwoordigde burger, zoals de BRP het kent. Alleen een burger heeft een
     * woonadres: een ander soort vertegenwoordigde krijgt `null` zonder aanroep van de bron. De vragende module (afval) beslist
     * wat ze met een `null` of een onvolledige [AanvangAdreshouding] doet.
     *
     * De aanvraag gaat over dezelfde koppeling en met dezelfde headers als [getPersoon], maar altijd met alleen de velden
     * `verblijfplaats` en `gemeenteVanInschrijving` (de gemeentecheck van de vragende module): het Woonadres hangt niet af van de velden die de tenant voor Mijn gegevens instelt. Een fout van de bron
     * (ook een 404) gaat als `KoppelingException` door en wordt nooit `null`.
     */
    suspend fun getWoonadres(authentication: PortalAuthentication): Woonadres? {
        val vertegenwoordigde = authentication.identiteit.vertegenwoordigde
        if (vertegenwoordigde !is Vertegenwoordigde.Burger) {
            return null
        }
        val configuratie = directory.module<BrpConfiguratie>()
        val brpApiRequest =
            BrpApiRequest(
                burgerservicenummer = listOf(vertegenwoordigde.identificatie),
                fields = WOONADRES_VELDEN,
            )
        return register
            .current(BrpTenantConfiguratie.MODULE, BrpTenantConfiguratie.PERSONEN)
            .post<BrpApiRequest, WoonadresAntwoord>("/personen", brpApiRequest, configuratie.aanvullendeHeaders)
            .personen
            .singleOrNull()
            ?.let { persoon -> persoon.verblijfplaats?.totWoonadres(persoon.gemeenteVanInschrijving?.code?.takeIf { it.isNotBlank() }) }
    }

    /** Toelatingslijst: alleen een binnenlands woonadres met postcode en huisnummer is een [Woonadres]; al het andere is `null`. */
    private fun WoonadresVerblijfplaats.totWoonadres(gemeenteVanInschrijving: String?): Woonadres? {
        val adres = verblijfadres
        if (type != TYPE_ADRES || functieAdres?.code != FUNCTIE_ADRES_WOONADRES) {
            return null
        }
        val postcode = adres?.postcode?.takeIf { it.isNotBlank() } ?: return null
        val huisnummer = adres.huisnummer ?: return null
        return Woonadres(
            straat = adres.officieleStraatnaam ?: adres.korteStraatnaam,
            huisnummer = huisnummer,
            huisletter = adres.huisletter,
            huisnummertoevoeging = adres.huisnummertoevoeging,
            postcode = postcode,
            woonplaats = adres.woonplaats,
            verblijfsobjectIdentificatie = adresseerbaarObjectIdentificatie,
            aanvangAdreshouding = datumVan.totAanvangAdreshouding(),
            gemeenteVanInschrijving = gemeenteVanInschrijving,
        )
    }

    /** De datum zoals de BRP haar kent; zonder `datumVan`, met een onbekend type of zonder de bij het type horende velden is ze [AanvangAdreshouding.Onbekend]. */
    private fun WoonadresDatum?.totAanvangAdreshouding(): AanvangAdreshouding =
        when (this?.type) {
            DATUM_TYPE_DATUM -> datum?.let { AanvangAdreshouding.Datum(it) }
            DATUM_TYPE_JAAR_MAAND -> jaarMaand()?.let { AanvangAdreshouding.JaarMaand(it) }
            DATUM_TYPE_JAAR -> jaar?.takeIf { it in 1..JAAR_MAX }?.let { AanvangAdreshouding.Jaar(Year.of(it)) }
            else -> null
        } ?: AanvangAdreshouding.Onbekend

    private fun WoonadresDatum.jaarMaand(): YearMonth? {
        if (jaar == null || jaar !in 1..JAAR_MAX || maand == null || maand !in 1..12) {
            return null
        }
        return YearMonth.of(jaar, maand)
    }

    /**
     * De bewoningen van een adres. Zonder `modules.brp` voor de tenant faalt dit gesloten (zoals [getPersoon]); alleen een ontbrekende
     * bewoningskoppeling (optioneel, `koppelingen.brp-bewoning`) of een 404 van de bron geeft `null`; een andere bronfout gaat naar de foutafhandelaar.
     */
    suspend fun getBewoningen(
        authentication: PortalAuthentication,
        adresseerbaarObjectIdentificatie: String,
    ): BewoningenApiResponse? = bewoningen(authentication, directory.module<BrpConfiguratie>(), adresseerbaarObjectIdentificatie)

    suspend fun getBewonersAantal(
        authentication: PortalAuthentication,
        adresseerbaarObjectIdentificatie: String,
        woonplaats: String? = null,
    ): Int? {
        val configuratie = directory.module<BrpConfiguratie>()
        if (allowedBewoningRequest(configuratie, woonplaats)) {
            return bewoningen(authentication, configuratie, adresseerbaarObjectIdentificatie)
                ?.bewoningen
                ?.firstOrNull()
                ?.bewoners
                ?.size
        }
        return null
    }

    private suspend fun bewoningen(
        authentication: PortalAuthentication,
        configuratie: BrpConfiguratie,
        adresseerbaarObjectIdentificatie: String,
    ): BewoningenApiResponse? {
        if (authentication.identiteit.vertegenwoordigde !is Vertegenwoordigde.Burger) {
            logger.warn { "Authentication is not supported" }
            return null
        }
        // De client hoort bij één tenant en wordt niet in een lambda bewaard: de aanroep haalt hem zelf op.
        try {
            register.current(BrpTenantConfiguratie.MODULE, BrpTenantConfiguratie.BEWONING)
        } catch (ex: ModuleNotConfiguredException) {
            // De bewoningskoppeling is optioneel: zonder die koppeling zijn er geen bewoningen (zoals vroeger zonder bewoningApiUrl).
            logger.warn { "Bewoningen ophalen kan niet: koppeling '${BrpTenantConfiguratie.BEWONING}' is voor deze tenant niet ingesteld" }
            return null
        }
        val request =
            BewoningenApiRequest(
                type = "BewoningMetPeildatum",
                peildatum = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd")),
                adresseerbaarObjectIdentificatie = adresseerbaarObjectIdentificatie,
            )
        return nietGevondenAlsNull {
            register
                .current(BrpTenantConfiguratie.MODULE, BrpTenantConfiguratie.BEWONING)
                .post<BewoningenApiRequest, BewoningenApiResponse>("/bewoningen", request, configuratie.aanvullendeHeaders)
        }
    }

    private fun determineOfficialLastName(persoon: BrpPersoon): String {
        if (persoon.naam == null) {
            return ""
        }
        if (persoon.naam.aanduidingNaamgebruik?.code == null) {
            return persoon.naam.lastName()
        }
        val lastNamePartner =
            persoon.partners
                ?.firstOrNull { it.naam != null }
                ?.naam
                ?.lastName()
                ?.trim() ?: ""

        return when (persoon.naam.aanduidingNaamgebruik.code) {
            AanduidingNaamGebruikBrpNaam.PARTNER.value -> {
                lastNamePartner
            }

            AanduidingNaamGebruikBrpNaam.PARTNER_EIGEN.value -> {
                "$lastNamePartner - ${persoon.naam.lastName()}"
            }

            AanduidingNaamGebruikBrpNaam.EIGEN_PARTNER.value -> {
                "${persoon.naam.lastName()} - $lastNamePartner"
            }

            else -> {
                persoon.naam.lastName()
            }
        }
    }

    private fun allowedBewoningRequest(
        configuratie: BrpConfiguratie,
        woonplaats: String? = null,
    ): Boolean {
        if (configuratie.toegestaneWoonplaatsenBewoning.isNotEmpty()) {
            if (woonplaats == null) {
                return false
            }

            if (woonplaats !in configuratie.toegestaneWoonplaatsenBewoning) {
                return false
            }
        }

        return true
    }

    companion object {
        val logger = KotlinLogging.logger {}

        /** De velden van de bevraging van het [Woonadres]: vast, want het Woonadres hangt niet af van de velden van de tenant. */
        private val WOONADRES_VELDEN = listOf("verblijfplaats", "gemeenteVanInschrijving")
        private const val TYPE_ADRES = "Adres"
        private const val FUNCTIE_ADRES_WOONADRES = "W"
        private const val DATUM_TYPE_DATUM = "Datum"
        private const val DATUM_TYPE_JAAR_MAAND = "JaarMaandDatum"
        private const val DATUM_TYPE_JAAR = "JaarDatum"
        private const val JAAR_MAX = 9999
    }
}