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

import okhttp3.mockwebserver.MockWebServer

/**
 * De ene OpenProduct-testserver van alle ITs van deze module, op de poort van de koppelingen van de testtenant
 * ([OpenProductTestTenantConfiguratie]). De testcontext is gedeeld en de koppeling bewaart zijn verbindingen: een server per testklasse
 * liet de gedeelde client een verbinding met de vorige server hergebruiken. Elke test zet zijn eigen dispatcher.
 */
object OpenProductMockServer {
    const val POORT = 9000

    val server: MockWebServer by lazy {
        MockWebServer().also {
            it.start(POORT)
            Runtime.getRuntime().addShutdownHook(Thread { val _ = runCatching { it.shutdown() } })
        }
    }
}