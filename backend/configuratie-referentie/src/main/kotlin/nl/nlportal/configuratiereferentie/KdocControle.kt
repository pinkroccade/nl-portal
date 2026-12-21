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
package nl.nlportal.configuratiereferentie

import com.google.devtools.ksp.processing.KSPLogger

/** De faalregel van ADR 0038: een constructorveld van een configuratieklasse zonder KDoc laat de build falen. */
object KdocControle {
    /** De optie `referentie.kdocVerplicht` van de processor: alleen `true` zet de regel aan. */
    fun verplicht(opties: Map<String, String>): Boolean = opties[ReferentieProcessor.OPTIE_KDOC_VERPLICHT] == "true"

    fun meld(
        zonderKdoc: Map<String, List<String>>,
        verplicht: Boolean,
        logger: KSPLogger,
    ) {
        zonderKdoc.forEach { (klasse, velden) ->
            val melding = "Configuratieklasse $klasse: geen KDoc bij ${velden.joinToString(", ")}"
            if (verplicht) logger.error(melding) else logger.warn(melding)
        }
    }
}