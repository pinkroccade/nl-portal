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
import org.springframework.boot.test.util.TestPropertyValues
import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.DynamicPropertyRegistry

/** Eén flagbestand voor alle testcontexts van deze module (OpenFeature is een JVM-brede singleton); de vereiste modules staan eerst, zodat `herstel` ze eerst weer aanzet. */
object OpenProductFlagFile {
    val vlaggen = ModuleFlagBestand(listOf(DOCUMENTENAPIS_MODULE, TAAK_MODULE, OPENPRODUCT_MODULE))
}

/** Zet het flagbestand in elke testcontext die [MetOpenProductVlaggen] draagt, zodat een IT geen eigen `@DynamicPropertySource` nodig heeft. */
class OpenProductFlagInitializer : ApplicationContextInitializer<ConfigurableApplicationContext> {
    override fun initialize(context: ConfigurableApplicationContext) {
        val waarden = mutableListOf<String>()
        OpenProductFlagFile.vlaggen.registreer(DynamicPropertyRegistry { naam, waarde -> waarden += "$naam=${waarde.get()}" })
        TestPropertyValues.of(*waarden.toTypedArray()).applyTo(context)
    }
}

@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@ContextConfiguration(initializers = [OpenProductFlagInitializer::class])
annotation class MetOpenProductVlaggen