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
package nl.nlportal.zgw.taak

import nl.nlportal.core.testing.ModuleFlagBestand
import nl.nlportal.core.testing.ModuleFlagInitializer
import org.springframework.test.context.ContextConfiguration

/** Eén flagbestand voor alle testcontexts van deze module (OpenFeature is een JVM-brede singleton). */
object TaakFlagFile {
    val vlaggen = ModuleFlagBestand(listOf(TAAK_MODULE))
}

class TaakFlagInitializer : ModuleFlagInitializer(TaakFlagFile.vlaggen::registreer)

/** Zet het flagbestand in de testcontext; ITs van deze module delen daardoor één context (geen eigen `@DynamicPropertySource` per klasse). */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@ContextConfiguration(initializers = [TaakFlagInitializer::class])
annotation class MetTaakVlaggen