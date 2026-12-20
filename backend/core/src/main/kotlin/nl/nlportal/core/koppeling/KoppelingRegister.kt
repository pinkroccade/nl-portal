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

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import nl.nlportal.core.modulestatus.ModuleStatusRegistry
import nl.nlportal.core.modulestatus.Oorzaak
import nl.nlportal.core.modulestatus.Runbook
import nl.nlportal.core.tenancy.GeheimenBron
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.tenancy.TenantContext
import nl.nlportal.core.tenancy.TenantDefinition
import nl.nlportal.core.tenancy.controleerOpstart
import nl.nlportal.core.util.ModuleNotConfiguredException
import nl.nlportal.core.util.requireConfigured
import org.springframework.web.reactive.function.client.WebClient
import java.net.URI
import java.time.Duration

/**
 * Het onveranderlijke register `OIN -> koppelingen`, bij opstarten volledig gebouwd: alle clients, limieten en circuit
 * breakers bestaan zodra het register bestaat. [current] leest de tenant uit de [TenantContext] (fail-closed: zonder tenant
 * volgt een fout, nooit een standaardtenant) en geeft de [KoppelingClient] van die tenant. Elke tenant en koppeling heeft
 * eigen authenticatie, een eigen limiet en een eigen circuit breaker.
 *
 * Een koppeling zonder (volledige) configuratie staat niet in het register en telt als "niet geconfigureerd": [current]
 * geeft dan een duidelijke fout en legt `NOT_CONFIGURED` vast in de modulestatus, onder de gevraagde module en koppeling (ADR 0030, besluit 4).
 * Een ongeldige basis-URL laat het bouwen van het register falen.
 */
class KoppelingRegister internal constructor(
    private val perTenant: Map<Oin, Map<String, KoppelingClient>>,
    private val status: ModuleStatusRegistry = ModuleStatusRegistry(),
) {
    /** De modulestatus waarin dit register zijn uitkomsten vastlegt (zichtbaar voor tests). */
    internal fun statusRegistry(): ModuleStatusRegistry = status

    /** De koppeling van de huidige tenant voor [module]: de gekozen koppeling, anders die met de modulenaam. */
    suspend fun current(
        module: String,
        koppeling: String? = null,
    ): KoppelingClient = voor(TenantContext.current(), module, koppeling)

    /**
     * Eén ronde van de actieve gezondheidscontrole (#667): per tenant en koppeling één lichte aanroep binnen [timeout], de uitkomst
     * vastgelegd in de modulestatus. De aanroepen lopen naast elkaar; de limiet en de circuit breaker van elke koppeling blijven gelden.
     * Er komt nooit een URL of een foutmelding in de log, alleen de vaste oorzaakcode.
     */
    suspend fun controleer(timeout: Duration) {
        coroutineScope {
            perTenant
                .flatMap { (oin, koppelingen) -> koppelingen.map { (naam, client) -> Triple(oin, naam, client) } }
                .map { (oin, naam, client) ->
                    async {
                        val oorzaak = client.controleer(timeout)
                        val voorheen = status.controleStand(oin, naam)?.opeenvolgendeFouten ?: 0
                        status.recordControle(oin, naam, oorzaak)
                        if (oorzaak != null && voorheen + 1 == status.drempel) {
                            logger.warn { "Tenant ${oin.value}: koppeling '$naam' is na ${status.drempel} mislukte controles verstoord ($oorzaak). ${Runbook.VERWIJZING}" }
                        }
                    }
                }.awaitAll()
        }
    }

    /** Registreert de breaker- en limietmetrics van alle tenants en koppelingen met de tags `oin` en `koppeling`. */
    fun bindMetrics(registry: MeterRegistry) {
        perTenant.forEach { (oin, koppelingen) -> koppelingen.values.forEach { it.bindMetrics(registry, oin) } }
    }

    internal fun voor(
        oin: Oin,
        module: String,
        koppeling: String?,
    ): KoppelingClient {
        val naam = koppeling ?: module
        return try {
            val koppelingen = perTenant[oin].requireConfigured(module, "koppelingen van de tenant")
            // De client legt zijn status onder de gevraagde module vast; de API is de naam van de koppeling.
            koppelingen[naam].requireConfigured(module, "koppeling '$naam'").voorModule(module)
        } catch (e: ModuleNotConfiguredException) {
            status.recordFailure(oin, module, naam, Oorzaak.NOT_CONFIGURED)
            throw e
        }
    }

    internal companion object {
        private val logger = KotlinLogging.logger {}

        /**
         * Bouwt het register voor de gemigreerde koppelingen per tenant. Een koppeling die niet te bouwen is weigert het opstarten,
         * met de OIN in de melding (story 14).
         */
        fun bouw(
            gemigreerd: Map<Oin, Map<String, Koppeling>>,
            webClientBuilder: WebClient.Builder,
            resilience: KoppelingResilienceInstellingen = KoppelingResilienceInstellingen(),
            zgwJwtGenerator: ZgwJwtGenerator = ZgwJwtGenerator(),
            status: ModuleStatusRegistry = ModuleStatusRegistry(),
        ): KoppelingRegister {
            val factory = KoppelingWebClientFactory(webClientBuilder, zgwJwtGenerator)
            return KoppelingRegister(
                gemigreerd.mapValues { (oin, koppelingen) ->
                    koppelingen.map { (naam, koppeling) -> naam to maakStrengeClient(factory, oin, naam, koppeling, resilience, status) }.toMap()
                },
                status,
            )
        }

        /**
         * De opstartbouw van het register voor [tenants]: eerst de opstartcontrole per tenant (regels voor koppelingen, naamruimte en
         * aanwezigheid van elk geheim, ook in `modules`), dan het register. De autoconfiguratie en de testhulp gebruiken deze ene route.
         */
        fun bouwUitTenants(
            tenants: List<TenantDefinition>,
            bron: GeheimenBron,
            webClientBuilder: WebClient.Builder,
            resilience: KoppelingResilienceInstellingen = KoppelingResilienceInstellingen(),
            zgwJwtGenerator: ZgwJwtGenerator = ZgwJwtGenerator(),
            status: ModuleStatusRegistry = ModuleStatusRegistry(),
        ): KoppelingRegister {
            tenants.forEach { it.controleerOpstart(bron) }
            return bouw(
                tenants.associate { tenant -> tenant.oin to tenant.koppelingen.mapValues { (naam, koppeling) -> koppeling.naarKoppeling(tenant.oin, naam, bron) } },
                webClientBuilder,
                resilience,
                zgwJwtGenerator,
                status,
            )
        }

        private fun maakStrengeClient(
            factory: KoppelingWebClientFactory,
            oin: Oin,
            naam: String,
            koppeling: Koppeling,
            resilience: KoppelingResilienceInstellingen,
            status: ModuleStatusRegistry,
        ): KoppelingClient =
            try {
                bouwClient(factory, oin, naam, koppeling, resilience, status)
            } catch (e: ModuleNotConfiguredException) {
                throw IllegalStateException("Tenant ${oin.value}: koppeling '$naam' is onvolledig: ${e.message}", e)
            } catch (e: IllegalArgumentException) {
                throw IllegalStateException("Tenant ${oin.value}: koppeling '$naam' is ongeldig: ${e.message}", e)
            }

        private fun bouwClient(
            factory: KoppelingWebClientFactory,
            oin: Oin,
            naam: String,
            koppeling: Koppeling,
            resilience: KoppelingResilienceInstellingen,
            status: ModuleStatusRegistry,
        ): KoppelingClient {
            val basis = basisUrl(naam, koppeling.url.requireConfigured(naam, "url"))
            val eigenHeader = koppeling.auth.headerName.takeIf { koppeling.auth.type == KoppelingAuthType.API_KEY }
            return KoppelingClient(naam, oin, basis, factory.webClient(naam, koppeling), KoppelingBewaker(naam, "${oin.value}/$naam", resilience), eigenHeader, status)
        }

        private fun basisUrl(
            naam: String,
            url: String,
        ): URI {
            val basis = runCatching { URI(url) }.getOrNull()
            // De reden noemt de URL niet: hij kan een geheim bevatten.
            require(basis != null && basis.host != null && basis.scheme?.lowercase() in setOf("http", "https")) { "Koppeling '$naam': de url is ongeldig" }
            return basis
        }
    }
}