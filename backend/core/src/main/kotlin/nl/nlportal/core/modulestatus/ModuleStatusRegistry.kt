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
package nl.nlportal.core.modulestatus

import nl.nlportal.core.tenancy.Oin
import java.time.Clock
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Reden waarom een API niet werkt. Bewust een vaste code: geen foutmelding, URL of geheim.
 * Volgorde = ernst: de eerste waarde wint als een module meerdere oorzaken heeft.
 *
 * [TOEGANG_GEWEIGERD]: de bron antwoordde 401 of 403 op de machine-identiteit van de koppeling (ADR 0030, besluit 4). De bron is dan niet
 * bruikbaar voor de inwoner, ook al antwoordt hij; de oorzaak staat alleen op het beheerendpoint en niet in de frontend.
 */
enum class Oorzaak { NOT_CONFIGURED, UNREACHABLE, TOEGANG_GEWEIGERD }

/** `UNKNOWN`: aangezet maar nog geen verkeer. `DISABLED`: uitgezet in de configuratie (geen storing). */
enum class ModuleState { UP, DEGRADED, NOT_CONFIGURED, UNKNOWN, DISABLED }

data class LaatsteFout(
    val oorzaak: Oorzaak,
    val tijdstip: Instant,
)

data class ApiStatus(
    val api: String,
    val bereikbaar: Boolean,
    val laatstGecontroleerd: Instant,
    val laatsteFout: LaatsteFout?,
)

/** The verdict on a module for one tenant (the OIN): the tenant file holds its configuration, its permission flag is on, and both together. */
data class TenantModuleStatus(
    val tenant: String,
    val geconfigureerd: Boolean,
    val flag: Boolean,
    val bruikbaar: Boolean,
)

/** De stand van een module voor één tenant (de OIN): een storing bij de ene gemeente raakt de stand van de andere niet. */
data class OinModuleStatus(
    val oin: String,
    val status: ModuleState,
    val reden: Oorzaak?,
    val apis: List<ApiStatus>,
)

/**
 * De stand van een module. [status] is de samenvatting over alle tenants met verkeer: de module is `UP` zodra minstens één tenant hem
 * kan gebruiken; een storing bij één gemeente meldt de module dus niet voor iedereen verstoord. De stand per tenant staat in [oins].
 */
data class ModuleStatus(
    val module: String,
    val status: ModuleState,
    val reden: Oorzaak?,
    val oins: List<OinModuleStatus>,
    /** The module matrix: one row per tenant for a module on the gate; empty for a module that is not (#521). */
    val tenants: List<TenantModuleStatus> = emptyList(),
)

/**
 * Passieve status per tenant (OIN), module en API, gevuld uit de laatste echte request-uitkomst (geen eigen polling).
 * Een succes wist de actuele storing maar bewaart de laatste fout voor de beheerder.
 */
class ModuleStatusRegistry(
    private val clock: Clock = Clock.systemUTC(),
) {
    private val apis = ConcurrentHashMap<Triple<String, String, String>, ApiStatus>()

    fun recordSuccess(
        oin: Oin,
        module: String,
        api: String,
    ) {
        apis.compute(Triple(oin.value, module, api)) { _, huidig ->
            ApiStatus(api, true, clock.instant(), huidig?.laatsteFout)
        }
    }

    fun recordFailure(
        oin: Oin,
        module: String,
        api: String,
        oorzaak: Oorzaak,
    ) {
        val nu = clock.instant()
        apis[Triple(oin.value, module, api)] = ApiStatus(api, false, nu, LaatsteFout(oorzaak, nu))
    }

    /** `enabled`: modulenaam naar aan/uit uit de configuratie; de modulenaam is dezelfde als bij `recordSuccess`/`recordFailure`. */
    fun snapshot(enabled: Map<String, Boolean> = emptyMap()): List<ModuleStatus> {
        val perModule = apis.entries.groupBy({ it.key.second }, { it.key.first to it.value })
        return (enabled.keys + perModule.keys).toSortedSet().map { module ->
            val oins =
                perModule[module]
                    .orEmpty()
                    .groupBy({ it.first }, { it.second })
                    .toSortedMap()
                    .map { (oin, lijst) -> stand(oin, lijst.sortedBy { it.api }) }
            val reden = oins.filter { it.status != ModuleState.UP }.mapNotNull { it.reden }.minOrNull()
            val status =
                when {
                    enabled[module] == false -> ModuleState.DISABLED
                    oins.isEmpty() -> ModuleState.UNKNOWN
                    oins.any { it.status == ModuleState.UP } -> ModuleState.UP
                    reden == Oorzaak.NOT_CONFIGURED -> ModuleState.NOT_CONFIGURED
                    else -> ModuleState.DEGRADED
                }
            ModuleStatus(module, status, reden.takeIf { status == ModuleState.NOT_CONFIGURED || status == ModuleState.DEGRADED }, oins)
        }
    }

    private fun stand(
        oin: String,
        lijst: List<ApiStatus>,
    ): OinModuleStatus {
        val reden = lijst.filter { !it.bereikbaar }.mapNotNull { it.laatsteFout?.oorzaak }.minOrNull()
        val status =
            when (reden) {
                null -> ModuleState.UP
                Oorzaak.NOT_CONFIGURED -> ModuleState.NOT_CONFIGURED
                else -> ModuleState.DEGRADED
            }
        return OinModuleStatus(oin, status, reden, lijst)
    }
}