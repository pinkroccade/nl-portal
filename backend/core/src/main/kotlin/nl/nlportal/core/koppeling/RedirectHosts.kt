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
package nl.nlportal.core.koppeling

import io.github.oshai.kotlinlogging.KLogger
import io.github.oshai.kotlinlogging.KotlinLogging
import java.net.URI
import java.util.Locale
import nl.nlportal.core.tenancy.ModuleOvertreding
import nl.nlportal.core.tenancy.Omgevingstype
import nl.nlportal.core.tenancy.TenantContext
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.tenancy.TenantDirectory

/**
 * De toets op een externe URL die de BFF aan de frontend teruggeeft (formulier-URL, betaal-URL): `https`, geen gebruikersinformatie
 * en een host uit de lijst die de module in het tenantbestand heeft (ASVS 3.7.2: een redirect gaat alleen naar een bekend adres).
 * Een lijstitem is een kleine-letter hostnaam met optioneel een poort: geen schema, pad of jokerteken.
 *
 * Een afwijking is een [KoppelingException] met soort [KoppelingFoutsoort.HOST_BINDING] en dus `KOPPELING_FOUT` voor de frontend.
 * Fout, log en [KoppelingProblem] noemen de URL nooit: hij komt van een bron en kan een geheim of persoonsgegeven bevatten.
 */
object RedirectHosts {
    private val logger: KLogger = KotlinLogging.logger {}

    private val LABEL = "[a-z0-9]([a-z0-9-]*[a-z0-9])?"
    private val HOSTNAAM = Regex("^$LABEL([.]$LABEL)*(:[0-9]{1,5})?$")
    private const val MAX_POORT = 65535

    /** Als [toets] met het omgevingstype van de tenant uit de [TenantContext] (fail-closed: zonder tenant een [TenantContextMissingException]). */
    suspend fun toets(
        module: String,
        url: String?,
        hosts: List<String>,
        directory: TenantDirectory,
    ): String = toets(module, url, hosts, (directory.forOin(TenantContext.current()) ?: throw TenantContextMissingException()).omgevingstype)

    /** Geeft [url] terug als hij mag naar de klant; anders een [KoppelingException] voor [module]. In `ONTWIKKELING` mag ook `http` naar `localhost`. */
    fun toets(
        module: String,
        url: String?,
        hosts: List<String>,
        omgevingstype: Omgevingstype,
    ): String {
        val reden = afwijking(url, hosts, omgevingstype) ?: return url!!
        val fout = KoppelingException.gesynthetiseerd(module, KoppelingFoutsoort.HOST_BINDING)
        logger.warn { "Externe URL geweigerd: module '$module', reden $reden, referentie ${fout.correlatieId}" }
        throw fout
    }

    private fun afwijking(
        url: String?,
        hosts: List<String>,
        omgevingstype: Omgevingstype,
    ): String? {
        val uri = url?.let { runCatching { URI(it) }.getOrNull() } ?: return "onbruikbare-url"
        val host = uri.host?.lowercase(Locale.ROOT)
        return when {
            host.isNullOrEmpty() -> "onbruikbare-url"
            uri.rawUserInfo != null -> "gebruikersinformatie"
            !schemaToegestaan(uri.scheme, host, omgevingstype) -> "schema"
            (if (uri.port == -1) host else "$host:${uri.port}") !in hosts -> "host-niet-in-lijst"
            else -> null
        }
    }

    private fun schemaToegestaan(
        schema: String?,
        host: String,
        omgevingstype: Omgevingstype,
    ): Boolean = schema == "https" || (schema == "http" && omgevingstype == Omgevingstype.ONTWIKKELING && host == "localhost")

    /** De overtredingen van een lijst in het tenantbestand onder [pad]: minstens één item, elk een geldige hostnaam. Het bericht noemt geen waarde. */
    fun valideer(
        pad: String,
        hosts: List<String>,
    ): List<ModuleOvertreding> {
        if (hosts.isEmpty()) return listOf(ModuleOvertreding(pad, "minstens een host"))
        return hosts.withIndex().filterNot { geldig(it.value) }.map {
            ModuleOvertreding("$pad[${it.index}]", "een hostnaam in kleine letters met optioneel een poort, zonder schema, pad of jokerteken")
        }
    }

    private fun geldig(host: String): Boolean = HOSTNAAM.matches(host) && host.substringAfter(':', "0").toInt() in 0..MAX_POORT
}