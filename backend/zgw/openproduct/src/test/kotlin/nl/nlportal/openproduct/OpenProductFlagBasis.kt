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
package nl.nlportal.openproduct

import nl.nlportal.core.testing.ModuleFlagBestand
import nl.nlportal.documentenapi.DOCUMENTENAPIS_MODULE
import nl.nlportal.zgw.taak.TAAK_MODULE
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

/** Basis van de ITs van deze module: één flagbestand voor alle testcontexts (OpenFeature is een JVM-brede singleton), alle flags aan. */
abstract class OpenProductFlagBasis {
    companion object {
        internal val vlaggen = ModuleFlagBestand(listOf(DOCUMENTENAPIS_MODULE, TAAK_MODULE, OPENPRODUCT_MODULE))

        @JvmStatic
        @DynamicPropertySource
        fun featureFlags(registry: DynamicPropertyRegistry) = vlaggen.registreer(registry)
    }
}