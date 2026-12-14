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
package nl.nlportal.zaken

import nl.nlportal.besluiten.BESLUITEN_MODULE
import nl.nlportal.core.testing.ModuleFlagBestand
import nl.nlportal.core.testing.ModuleFlagInitializer
import nl.nlportal.documentenapi.DOCUMENTENAPIS_MODULE
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.QueueDispatcher
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Import
import org.springframework.test.context.ContextConfiguration
import java.util.concurrent.TimeUnit

/** Eén flagbestand voor alle testcontexts van deze module (OpenFeature is een JVM-brede singleton); de vereiste module staat eerst, zodat `herstel` hem eerst weer aanzet. */
object ZakenFlagFile {
    val vlaggen = ModuleFlagBestand(listOf(DOCUMENTENAPIS_MODULE, ZAKEN_MODULE, BESLUITEN_MODULE))
}

class ZakenFlagInitializer : ModuleFlagInitializer(ZakenFlagFile.vlaggen::registreer)

/**
 * De ene Open Zaak-testserver van de ITs van deze module die zonder `integration`-tag draaien (dynamische poort: een vaste poort botst met een lokale
 * Open Zaak, #562). De testcontext is gedeeld en de koppeling bewaart zijn verbindingen: een server per testklasse liet de gedeelde client een
 * verbinding met de vorige server hergebruiken. Elke test zet zijn eigen dispatcher; [herstel] haalt wat een vorige klasse achterliet weg.
 */
object ZakenMockServer {
    val server: MockWebServer by lazy {
        MockWebServer().also {
            it.start()
            Runtime.getRuntime().addShutdownHook(Thread { val _ = runCatching { it.shutdown() } })
        }
    }

    val url: String get() = server.url("/").toString()

    /** Terug naar de wachtrij-dispatcher zonder wachtrij of vastgelegde verzoeken van een vorige testklasse. */
    fun herstel() {
        server.dispatcher = QueueDispatcher()
        while (server.takeRequest(1, TimeUnit.MILLISECONDS) != null) {
            // leegmaken
        }
    }
}

/** Tenant Bosrand met koppelingen naar [ZakenMockServer]. */
@TestConfiguration
class ZakenSharedTestConfiguratie : ZakenTestTenantConfiguratie({ ZakenMockServer.url })

/** Zet tenant en flagbestand in de testcontext; ITs met deze annotatie delen één context (geen eigen `@TestConfiguration` of `@DynamicPropertySource`). */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@Import(ZakenSharedTestConfiguratie::class)
@ContextConfiguration(initializers = [ZakenFlagInitializer::class])
annotation class MetZakenVlaggen