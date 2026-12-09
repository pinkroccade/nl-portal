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
package nl.nlportal.architecture.fixtures.foutclean

/** De fixture-variant van `BekendeFout`: de fixtures implementeren deze interface in plaats van het echte type. */
interface FixtureFout {
    val code: String

    val melding: String
}

/** Een enum met vaste teksten, zoals de regel vereist. */
enum class SchoneFout(
    override val code: String,
    override val melding: String,
) : FixtureFout {
    EEN("FIXTURE_EEN", "Een vaste melding."),
    TWEE("FIXTURE_TWEE", "Een andere vaste melding."),
}

/**
 * Een enum waarvan een item een eigen body heeft: de compiler maakt daarvan een anonieme subklasse met de naam van het item
 * (`SchoneFoutMetBody$EEN`). Die subklasse hoort bij de enum en is geen overtreding.
 */
enum class SchoneFoutMetBody(
    override val melding: String,
) : FixtureFout {
    EEN("Een vaste melding.") {
        override val code: String
            get() = "FIXTURE_EEN"
    },
    TWEE("Een andere vaste melding."),
    ;

    override val code: String
        get() = "FIXTURE_TWEE"
}