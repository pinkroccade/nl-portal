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

import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.beans.factory.InitializingBean
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.core.env.Environment
import java.net.URI

/**
 * Weigert het opstarten met een onveilige Redis-verbinding zodra een tenant het omgevingstype `productie` of `acceptatie` heeft:
 * zonder TLS (#799), zonder host of met alleen de lokale standaardhost, en zonder wachtwoord (#841). Over die verbinding gaan de
 * sessies met de identiteit. Een tenant `test` of `ontwikkeling` mag zonder.
 *
 * De TLS-eis heeft één bewuste uitzondering: `nl-portal.redis.tls-verplicht=false` (`NLPORTAL_REDIS_TLS_VERPLICHT`) laat Redis zonder TLS toe
 * voor een cel waar het verkeer naar Redis op een andere manier is afgeschermd (bijvoorbeeld binnen het cluster met een NetworkPolicy).
 * Alleen een expliciet `false` telt; elke andere waarde laat de eis aanstaan. Host en wachtwoord blijven verplicht, en de start logt
 * een waarschuwing zodat de keuze zichtbaar blijft.
 *
 * De applicatieconfiguratie geeft `REDIS_HOST` de standaardwaarde `localhost` en `REDIS_PASSWORD` een lege waarde, zodat lokaal en in
 * compose niets hoeft. Een ontbrekende `REDIS_HOST` is daarom niet leeg maar loopback; een loopback-host telt hier als ontbrekend,
 * want een productie- of acceptatiecel heeft Redis niet op dezelfde machine. Host en wachtwoord uit een `spring.data.redis.url`
 * tellen mee, zoals Spring Boot ze daaruit afleidt (is er een url, dan komen die velden uit de url en tellen de eigenschappen host en password niet mee).
 *
 * Zonder tenants valt niets te weigeren: dan is er geen productie- of acceptatietenant en blijft een lege testomgeving startbaar.
 * Dit wijkt bewust af van de sessiesleutel (#796), die bij nul tenants als ontwikkeling telt; daar is "alles ontwikkeling" de
 * veilige uitkomst, hier is "geen productie of acceptatie" dat. De meldingen noemen nooit een host, gebruiker of wachtwoord.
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
        if (verplicht.isEmpty()) return emptyList()
        val typen = verplicht.joinToString { it.waarde }
        val fouten = mutableListOf<String>()
        if (!tlsAan() && tlsVerplicht()) {
            fouten +=
                "TLS naar Redis staat uit terwijl een tenant omgevingstype $typen heeft; " +
                "zet $SSL op true (REDIS_SSL) en gebruik zo nodig een rediss://-url. Over deze verbinding gaan de sessies"
        }
        if (!tlsAan() && !tlsVerplicht()) {
            logger.warn { "TLS naar Redis staat uit terwijl een tenant omgevingstype $typen heeft; $TLS_VERPLICHT is false. Zorg dat het verkeer naar Redis op een andere manier is afgeschermd" }
        }
        val url = url()
        val host = if (url != null) url.host else environment.getProperty(HOST)
        if (host.isNullOrBlank() || loopback(host)) {
            fouten += "De Redis-host ontbreekt of is de lokale standaard terwijl een tenant omgevingstype $typen heeft; zet REDIS_HOST op de host van de Redis van de cel"
        }
        val wachtwoord = if (url != null) url.userInfo?.substringAfter(":", "") else environment.getProperty(PASSWORD)
        if (wachtwoord.isNullOrBlank()) {
            fouten += "Het Redis-wachtwoord ontbreekt terwijl een tenant omgevingstype $typen heeft; zet REDIS_PASSWORD op het wachtwoord van de ACL-gebruiker"
        }
        return fouten
    }

    /** Standaard aan; alleen een expliciet `false` zet de eis uit. */
    private fun tlsVerplicht(): Boolean =
        !environment
            .getProperty(TLS_VERPLICHT)
            .orEmpty()
            .trim()
            .equals("false", ignoreCase = true)

    private fun url(): URI? =
        environment
            .getProperty(URL)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { runCatching { URI(it) }.getOrNull() }

    private fun loopback(host: String): Boolean {
        val h = host.trim().removeSurrounding("[", "]").lowercase()
        return h == "localhost" || h == "::1" || h == "0:0:0:0:0:0:0:1" || h.startsWith("127.")
    }

    /**
     * Dezelfde afleiding als Spring Boot 4.2 (`DataRedisProperties.Ssl.isEnabled` en `LettuceConnectionConfiguration`): TLS staat aan als
     * `ssl.enabled` true is, of `ssl.bundle` gezet is zolang `enabled` geen waarde heeft, of de url het schema `rediss` heeft.
     * Zonder waarde of met een lege waarde is TLS uit; er is geen standaard "aan" (die staat alleen in de applicatieconfiguratie).
     * De url heeft geen voorrang: `redis://` met ssl aan gebruikt TLS, `rediss://` met ssl uit ook.
     */
    private fun tlsAan(): Boolean {
        val binder = Binder.get(environment)
        val enabled = binder.bind(SSL, Boolean::class.javaObjectType).orElse(null)
        val bundleGezet = !environment.getProperty(BUNDLE).isNullOrBlank()
        val rediss = environment.getProperty(URL)?.trim()?.startsWith("rediss:", ignoreCase = true) == true
        return (enabled ?: bundleGezet) || rediss
    }

    private companion object {
        private val logger = KotlinLogging.logger {}
        const val TLS_VERPLICHT = "nl-portal.redis.tls-verplicht"
        const val SSL = "spring.data.redis.ssl.enabled"
        const val BUNDLE = "spring.data.redis.ssl.bundle"
        const val URL = "spring.data.redis.url"
        const val HOST = "spring.data.redis.host"
        const val PASSWORD = "spring.data.redis.password"
    }
}