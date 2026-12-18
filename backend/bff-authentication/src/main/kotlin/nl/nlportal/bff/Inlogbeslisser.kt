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
package nl.nlportal.bff

import nl.nlportal.core.tenancy.Betrouwbaarheidsniveau
import nl.nlportal.core.tenancy.Inlogmiddel
import nl.nlportal.core.tenancy.TenantDefinition
import nl.nlportal.portal.authentication.domain.Gebruiker
import nl.nlportal.portal.authentication.domain.Identiteit
import nl.nlportal.portal.authentication.domain.Vertegenwoordigde
import org.springframework.security.oauth2.core.oidc.OidcIdToken
import java.time.Duration
import java.time.Instant

/** Wat de callback beslist: een identiteit, of een weigering met een vaste reden. */
sealed interface Inlogbeslissing {
    data class Toegestaan(
        val identiteit: Identiteit,
    ) : Inlogbeslissing

    data class Geweigerd(
        val reden: Reden,
        val actor: Actor?,
    ) : Inlogbeslissing
}

/**
 * De controles op het ID-token bij de callback (ADR 0022, ASVS 10.5): niet alleen bij de redirect. Spring valideert al
 * handtekening, `iss`, `aud`, `exp` en `nonce`; hier volgen de eisen van NL Portal. De BFF kent alleen het claimcontract van
 * ADR 0035, geen DigiD, eHerkenning of Yivi: Keycloak zet de gegevens van elke koppeling om naar dat contract.
 *
 *  - inlogmiddel uit een claim die een IdP-mapper zet (nooit uit de hint), en het middel staat aan voor de tenant;
 *  - digid-machtigen en eHerkenning worden geweigerd (eHerkenning is nog niet gebouwd);
 *  - geen BSN-claim (`nin`, `legal_subject`, `legal_subject_id`) in het ID-token: die horen alleen in de userinfo, anders weigert de login (vangnet);
 *  - geen vertegenwoordiging (`legal_subject` of `legal_subject_id`, uit de userinfo) en geen `kvk`-claim (ID-token of userinfo) zolang machtigen en eHerkenning uit staan;
 *  - per inlogmiddel de verplichte claims ([VERPLICHT]): `nin` en `nin_type` uit de userinfo, `acr` uit het ID-token;
 *  - `acr` is al genormaliseerd door Keycloak naar een van de vier niveaunamen ([Betrouwbaarheidsniveau]), minstens het minimum van de
 *    tenant; een onbekende of lege waarde geldt als afwezig en wordt geweigerd;
 *  - `nin` volgens [NinNormalisatie]: `nin_type` moet een bekend type zijn (nu `BSN`), een sectorcode voor het nummer (`<sectorcode>:<nummer>`)
 *    moet bij dat type passen, daarna negen cijfers met geldige elfproef. Het BSN komt nooit uit het ID-token (dat gaat als `id_token_hint` de
 *    browser in) en nooit in een event of logregel, alleen de vaste reden;
 *  - een verse login: `auth_time` is niet ouder dan het begin van de login (`prompt=login`), zodat Keycloak niet stil
 *    een bestaande sessie teruggeeft.
 */
class Inlogbeslisser {
    fun beslis(
        tenant: TenantDefinition,
        idToken: OidcIdToken,
        userInfo: Map<String, Any>,
        loginStart: Instant?,
    ): Inlogbeslissing {
        val issuer = idToken.issuer?.toString()
        val subject = idToken.subject
        val actor = if (issuer != null && subject != null) Actor(issuer, subject) else null

        fun weiger(reden: Reden) = Inlogbeslissing.Geweigerd(reden, actor)

        if (issuer != tenant.authenticatie.issuer) return weiger(Reden.ISSUER)
        if (idToken.claims["azp"]?.let { it != tenant.authenticatie.clientId } == true ||
            idToken.audience?.contains(tenant.authenticatie.clientId) != true
        ) {
            return weiger(Reden.CLIENT)
        }
        if (subject.isNullOrBlank()) return weiger(Reden.SUBJECT)

        val middel = (idToken.claims[CLAIM_INLOGMIDDEL] as? String)?.let { naam -> Inlogmiddel.entries.firstOrNull { it.waarde == naam } }
        if (middel == null) return weiger(Reden.INLOGMIDDEL_ONBEKEND)
        if (middel !in tenant.inlogmiddelen) return weiger(Reden.INLOGMIDDEL_UIT)
        if (middel !in ONDERSTEUND) return weiger(Reden.INLOGMIDDEL_NIET_ONDERSTEUND)

        // Defense in depth: het ID-token gaat als `id_token_hint` de browser in en hoort geen BSN te dragen (realm-drift).
        if (BSN_CLAIMS.any { idToken.claims.containsKey(it) }) return weiger(Reden.BSN_IN_ID_TOKEN)
        // Een vertegenwoordigde (BSN van de vertegenwoordigde) staat net als het BSN alleen in de userinfo. De Keycloak-provider schrijft bij
        // "geen LegalSubjectID" bewust een lege notitie (overschrijft een oude waarde bij SSO-hergebruik): leeg of blanco is dus geen
        // vertegenwoordiging; elke andere waarde weigert.
        if (isVertegenwoordiging(userInfo)) return weiger(Reden.VERTEGENWOORDIGING)
        // `kvk` is gereserveerd voor eHerkenning (ADR 0035) en hoort in de userinfo; weiger hem ook in het ID-token.
        if (idToken.claims[CLAIM_KVK] != null || userInfo[CLAIM_KVK] != null) return weiger(Reden.KVK_IDENTITEIT)

        val acr = idToken.claims[CLAIM_ACR]
        if (acr == null || (acr as? String)?.isEmpty() == true) return weiger(Reden.NIVEAU_ONTBREEKT)
        val niveau = (acr as? String)?.let { naam -> Betrouwbaarheidsniveau.entries.firstOrNull { it.waarde == naam } } ?: return weiger(Reden.NIVEAU_ONBEKEND)
        if (niveau < tenant.minimumNiveau) return weiger(Reden.NIVEAU_TE_LAAG)

        // Verplichte claims per middel: een ontbrekende `nin_type` is een eigen reden; een ontbrekende `nin` valt onder een ongeldig BSN.
        if (CLAIM_NIN_TYPE in VERPLICHT.getValue(middel) && userInfo[CLAIM_NIN_TYPE] == null) return weiger(Reden.NIN_TYPE)
        val bsn =
            when (val nin = NinNormalisatie.normaliseer(userInfo[CLAIM_NIN], userInfo[CLAIM_NIN_TYPE])) {
                is NinNormalisatie.Uitkomst.OnbekendType -> return weiger(Reden.NIN_TYPE)
                is NinNormalisatie.Uitkomst.Ongeldig -> return weiger(Reden.BSN_ONGELDIG)
                is NinNormalisatie.Uitkomst.Bsn -> nin.nummer
            }

        val authTime = idToken.authenticatedAt
        if (loginStart == null || authTime == null || authTime.isBefore(loginStart.minus(AUTH_TIME_MARGE))) return weiger(Reden.AUTH_TIME)

        return Inlogbeslissing.Toegestaan(
            Identiteit(
                gebruiker = Gebruiker(issuer, subject, middel, niveau),
                vertegenwoordigde = Vertegenwoordigde.Burger(bsn),
            ),
        )
    }

    /** Een aanwezige `legal_subject` of `legal_subject_id` die niet leeg of blanco is; een niet-tekstwaarde telt als vertegenwoordiging (fail-closed). */
    private fun isVertegenwoordiging(userInfo: Map<String, Any>): Boolean =
        VERTEGENWOORDIGING_CLAIMS.any { naam ->
            val claim = userInfo[naam] ?: return@any false
            (claim as? String)?.isBlank() != true
        }

    companion object {
        const val CLAIM_INLOGMIDDEL = "inlogmiddel"
        const val CLAIM_ACR = "acr"
        const val CLAIM_NIN = "nin"
        const val CLAIM_LEGAL_SUBJECT_ID = "legal_subject_id"
        const val CLAIM_LEGAL_SUBJECT = "legal_subject"
        const val CLAIM_KVK = "kvk"
        const val CLAIM_NIN_TYPE = "nin_type"

        private val VERTEGENWOORDIGING_CLAIMS = listOf(CLAIM_LEGAL_SUBJECT, CLAIM_LEGAL_SUBJECT_ID)

        /** Claims met een BSN: ze horen alleen in de userinfo, nooit in het ID-token (dat gaat als `id_token_hint` de browser in). */
        private val BSN_CLAIMS = listOf(CLAIM_NIN) + VERTEGENWOORDIGING_CLAIMS

        /**
         * De verplichte claims per inlogmiddel (ADR 0035): `nin` en `nin_type` uit de userinfo en `acr` uit het ID-token. Elk ondersteund
         * middel levert hetzelfde contract; de koppeling in Keycloak zorgt dat de waarden erin staan. Een middel dat hier niet in staat
         * (eHerkenning, DigiD Machtigen) is niet ondersteund en wordt vóór deze tabel geweigerd.
         */
        internal val VERPLICHT: Map<Inlogmiddel, Set<String>> =
            setOf(Inlogmiddel.DIGID, Inlogmiddel.YIVI, Inlogmiddel.GEBRUIKERSNAAM).associateWith { setOf(CLAIM_NIN, CLAIM_NIN_TYPE, CLAIM_ACR) }

        private val ONDERSTEUND = VERPLICHT.keys

        /** Keycloak mag `auth_time` iets eerder zetten dan ons begin van de login (klokverschil). */
        val AUTH_TIME_MARGE: Duration = Duration.ofSeconds(60)
    }
}