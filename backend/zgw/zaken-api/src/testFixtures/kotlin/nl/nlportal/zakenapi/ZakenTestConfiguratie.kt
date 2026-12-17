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
package nl.nlportal.zakenapi

import nl.nlportal.zakenapi.client.ZaakBronConfiguratie
import nl.nlportal.zakenapi.client.ZaakBronKoppelingen
import nl.nlportal.zakenapi.client.ZakenConfiguratie

/** Bouwstenen voor tests van modules die `modules.zaken` nodig hebben; de standaardwaarden volgen de koppelingsnamen van de testtenants. */
object ZakenTestConfiguratie {
    /** De sleutel van de bron in tests die maar één bron hebben. */
    const val HOOFDBRON = "zaken"

    fun bron(
        sleutel: String = HOOFDBRON,
        zaken: String = "zakenapi",
        catalogi: String = "catalogiapi",
        documenten: String = "documenten-api",
        uitgeslotenZaaktypen: List<String> = emptyList(),
        nnpKvkQueryIdentificatoren: Boolean = false,
        bronorganisatie: String? = null,
        label: String = "Zaken",
        deadline: java.time.Duration? = null,
        // De testdefault is uit zodat een test van een leesbron niet per zaak een rollenantwoord hoeft te klaren; productie heeft het standaard aan.
        rolNafilter: Boolean = false,
    ): Pair<String, ZaakBronConfiguratie> =
        sleutel to
            ZaakBronConfiguratie(
                label = mapOf("nl" to label, "en" to "$label (en)"),
                koppelingen = ZaakBronKoppelingen(zaken = zaken, catalogi = catalogi, documenten = documenten),
                zgwVersie = "1.5",
                uitgeslotenZaaktypen = uitgeslotenZaaktypen,
                nnpKvkQueryIdentificatoren = nnpKvkQueryIdentificatoren,
                bronorganisatie = bronorganisatie,
                deadline = deadline,
                rolNafilter = rolNafilter,
            )

    /** `modules.zaken` met één bron (de hoofdbron), zoals een tenant voorheen met `modules.zakenapi` had. */
    fun enkeleBron(
        uitgeslotenZaaktypen: List<String> = emptyList(),
        nnpKvkQueryIdentificatoren: Boolean = false,
    ) = ZakenConfiguratie(bronnen = mapOf(bron(uitgeslotenZaaktypen = uitgeslotenZaaktypen, nnpKvkQueryIdentificatoren = nnpKvkQueryIdentificatoren)))

    fun metBronnen(
        vararg bronnen: Pair<String, ZaakBronConfiguratie>,
        hoofdbron: String? = null,
    ) = ZakenConfiguratie(hoofdbron = hoofdbron, bronnen = bronnen.toMap())
}