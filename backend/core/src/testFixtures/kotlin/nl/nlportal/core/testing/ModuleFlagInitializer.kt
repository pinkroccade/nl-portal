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
package nl.nlportal.core.testing

import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.core.env.MapPropertySource
import org.springframework.test.context.DynamicPropertyRegistry

/**
 * Zet het flagbestand van een module in een testcontext via een `@ContextConfiguration(initializers = ...)`, meestal achter een eigen meta-annotatie
 * per module. Een `@DynamicPropertySource` in elke IT geeft elke testklasse een eigen cache-sleutel in Spring's contextcache, dus een eigen
 * context; een initializer is per klasse gelijk en laat alle ITs van een module één context delen.
 */
abstract class ModuleFlagInitializer(
    private val registreer: (DynamicPropertyRegistry) -> Unit,
) : ApplicationContextInitializer<ConfigurableApplicationContext> {
    override fun initialize(context: ConfigurableApplicationContext) {
        val waarden = mutableMapOf<String, Any>()
        registreer(DynamicPropertyRegistry { naam, waarde -> waarden[naam] = waarde.get()!! })
        context.environment.propertySources.addFirst(MapPropertySource("moduleFlagBestand", waarden))
    }
}