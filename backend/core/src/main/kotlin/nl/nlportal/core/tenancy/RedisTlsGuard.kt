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
package nl.nlportal.core.tenancy

import org.springframework.beans.factory.InitializingBean
import org.springframework.core.env.Environment

/**
 * Weigert het opstarten zonder TLS naar Redis zodra een tenant het omgevingstype `productie` of `acceptatie` heeft. Over die
 * verbinding gaan de sessies met de identiteit (#799). Een tenant `test` of `ontwikkeling` mag zonder TLS.
 *
 * Zonder tenants valt niets te weigeren: dan is er geen productie- of acceptatietenant en blijft een lege testomgeving startbaar.
 * Dit wijkt bewust af van de sessiesleutel (#796), die bij nul tenants als ontwikkeling telt; daar is "alles ontwikkeling" de
 * veilige uitkomst, hier is "geen productie of acceptatie" dat. De melding noemt nooit de host of de inloggegevens uit een URL.
 */
class RedisTlsGuard(
    private val environment: Environment,
    private val omgevingstypen: () -> List<Omgevingstype>,
) : InitializingBean {
    override fun afterPropertiesSet() {
        val fouten = controleer()
        check(fouten.isEmpty()) { "Ongeldige Redis-configuratie:\n" + fouten.joinToString("\n") { " - $it" } }
    }

    fun controleer(): List<String> {
        val verplicht = omgevingstypen().filter { it == Omgevingstype.PRODUCTIE || it == Omgevingstype.ACCEPTATIE }.toSet()
        if (verplicht.isEmpty() || tlsAan()) return emptyList()
        return listOf(
            "TLS naar Redis staat uit terwijl een tenant omgevingstype ${verplicht.joinToString { it.waarde }} heeft; " +
                "zet $SSL op true (REDIS_SSL) en gebruik zo nodig een rediss://-url. Over deze verbinding gaan de sessies",
        )
    }

    /** Spring Boot leidt TLS uit het schema van `spring.data.redis.url` af als die gezet is; anders beslist de ssl-instelling (standaard uit in Boot, hier aan in de applicatieconfiguratie). */
    private fun tlsAan(): Boolean {
        val url = environment.getProperty(URL)?.trim()
        if (!url.isNullOrEmpty()) return url.startsWith("rediss:", ignoreCase = true)
        return environment.getProperty(SSL, Boolean::class.java, true)
    }

    private companion object {
        const val SSL = "spring.data.redis.ssl.enabled"
        const val URL = "spring.data.redis.url"
    }
}