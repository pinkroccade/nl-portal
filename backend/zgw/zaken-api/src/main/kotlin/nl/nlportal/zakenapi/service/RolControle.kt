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

import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.domain.Vertegenwoordigde
import nl.nlportal.zakenapi.domain.ZaakRol

/**
 * Het rol-nafilter van een leesbron (ZB-Z4): beslist in de backend, uit de rollen die de bron teruggeeft, of de inwoner of het bedrijf uit de
 * sessie een rol `initiator` bij de zaak heeft. Zo komt de identificatie nooit in een URL naar de bron (ZB-Z5) en hoeft de bron het
 * rolfilter niet toe te passen. Het criterium is dat van de rolquery van de hoofdbron: één rol moet omschrijving én identificatie dragen.
 * Bij twijfel (een onbekend of ontbrekend veld) geen toegang.
 */
internal object RolControle {
    private const val INITIATOR = "initiator"

    fun dekt(
        rollen: List<ZaakRol>,
        authentication: PortalAuthentication,
        nnpKvkQueryIdentificatoren: Boolean,
    ): Boolean = rollen.any { dekt(it, authentication, nnpKvkQueryIdentificatoren) }

    private fun dekt(
        rol: ZaakRol,
        authentication: PortalAuthentication,
        nnp: Boolean,
    ): Boolean {
        if (!INITIATOR.equals(rol.omschrijvingGeneriek, ignoreCase = true)) return false
        val identificatie = rol.betrokkeneIdentificatie ?: return false
        return when (val vertegenwoordigde = authentication.identiteit.vertegenwoordigde) {
            is Vertegenwoordigde.Burger -> {
                identificatie.waarde("inpBsn") == vertegenwoordigde.bsn
            }

            is Vertegenwoordigde.Bedrijf -> {
                val vestiging = vertegenwoordigde.vestigingsnummer
                val kvkSleutel = if (nnp || vestiging != null) "kvkNummer" else "annIdentificatie"
                identificatie.waarde(kvkSleutel) == vertegenwoordigde.kvkNummer &&
                    (vestiging == null || identificatie.waarde("vestigingsNummer") == vestiging)
            }
        }
    }

    /** De waarde onder [sleutel], plat of onder een type-sleutel (`natuurlijkPersoon`, `nietNatuurlijkPersoon`, `vestiging`); alleen een niet-lege tekst telt. */
    private fun Map<String, Any?>.waarde(sleutel: String): String? {
        val plat = this[sleutel] as? String
        val genest = values.filterIsInstance<Map<*, *>>().firstNotNullOfOrNull { it[sleutel] as? String }
        return (plat ?: genest)?.takeIf { it.isNotBlank() }
    }
}