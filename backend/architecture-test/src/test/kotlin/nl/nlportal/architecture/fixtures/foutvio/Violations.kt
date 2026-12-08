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
package nl.nlportal.architecture.fixtures.foutvio

import nl.nlportal.architecture.fixtures.foutclean.FixtureFout

/** Een gewone klasse die een bekende fout voorstelt: de tekst kan tijdens runtime veranderen, dus de regel wijst haar af. */
class GewoneFout(
    override val melding: String,
) : FixtureFout {
    override val code: String
        get() = "FIXTURE_GEWOON"
}

/** Een singleton dat een bekende fout voorstelt: geen enum, dus de regel wijst het af. */
object FoutObject : FixtureFout {
    override val code: String
        get() = "FIXTURE_OBJECT"

    override val melding: String
        get() = "Melding van $code"
}