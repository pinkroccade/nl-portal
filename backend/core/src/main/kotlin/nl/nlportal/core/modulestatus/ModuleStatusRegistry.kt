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
    /** De gezondheid voor deze tenant: `NOT_CONFIGURED` of `DISABLED` als de module niet bruikbaar is, anders `UP`, `DEGRADED` of `UNKNOWN` (#667). */
    val gezondheid: ModuleState = ModuleState.UNKNOWN,
    /** De meest recente fout van de controle of een echte aanroep, ook na herstel; `null` zolang er geen fout was. */
    val laatsteFout: LaatsteFout? = null,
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

/** De uitkomst van de actieve controle van één koppeling van één tenant; [opeenvolgendeFouten] telt de mislukkingen sinds het laatste succes. */
data class ControleStand(
    val opeenvolgendeFouten: Int,
    val laatstGecontroleerd: Instant,
    val laatsteFout: LaatsteFout?,
)

/**
 * De gezondheid van een module voor één tenant uit passieve stand en actieve controle samen. [status] is `UP`, `DEGRADED` of `UNKNOWN`
 * (nog niets gemeten); [laatsteFout] is de meest recente fout van beide bronnen, ook als de module inmiddels hersteld is.
 */
data class ModuleGezondheidStand(
    val status: ModuleState,
    val laatsteFout: LaatsteFout?,
)

/**
 * Status per tenant (OIN), module en API. De passieve stand komt uit de laatste echte request-uitkomst; daarnaast legt de actieve
 * gezondheidscontrole (#667) per tenant en koppeling vast of de bron antwoordt, zodat een module zonder verkeer niet onbekend blijft.
 * Een succes wist de actuele storing maar bewaart de laatste fout voor de beheerder.
 */
class ModuleStatusRegistry(
    private val clock: Clock = Clock.systemUTC(),
    /** Het aantal opeenvolgende mislukte controles waarna een koppeling `DEGRADED` is; één succes herstelt (drempel tegen flapperen). */
    val drempel: Int = STANDAARD_DREMPEL,
) {
    private val apis = ConcurrentHashMap<Triple<String, String, String>, ApiStatus>()
    private val controles = ConcurrentHashMap<Pair<String, String>, ControleStand>()

    /**
     * Legt de uitkomst van de actieve controle van [koppeling] (de naam in het tenantbestand) vast; [oorzaak] is `null` bij een succes.
     * Een succes zet de teller terug maar bewaart de laatste fout voor de beheerder.
     */
    fun recordControle(
        oin: Oin,
        koppeling: String,
        oorzaak: Oorzaak?,
    ) {
        val nu = clock.instant()
        controles.compute(oin.value to koppeling) { _, huidig ->
            if (oorzaak == null) {
                ControleStand(0, nu, huidig?.laatsteFout)
            } else {
                ControleStand((huidig?.opeenvolgendeFouten ?: 0) + 1, nu, LaatsteFout(oorzaak, nu))
            }
        }
    }

    fun controleStand(
        oin: Oin,
        koppeling: String,
    ): ControleStand? = controles[oin.value to koppeling]

    /**
     * De gezondheid van een module voor [oin]: het slechtste van de passieve stand van de [bronnen] (de modulenaam waaronder
     * `register.current` vastlegt) en de actieve controle van de [koppelingen] van de module. Een bron die `NOT_CONFIGURED` meldt is geen
     * storing: de gate zet zo'n module al uit.
     */
    fun gezondheid(
        oin: Oin,
        bronnen: Set<String>,
        koppelingen: Set<String>,
    ): ModuleGezondheidStand {
        val passief =
            apis.entries
                .filter { it.key.first == oin.value && it.key.second in bronnen }
                .map { it.value }
                .filter { it.bereikbaar || it.laatsteFout?.oorzaak != Oorzaak.NOT_CONFIGURED }
        val actief = koppelingen.mapNotNull { controles[oin.value to it] }
        val verstoord = passief.any { !it.bereikbaar } || actief.any { it.opeenvolgendeFouten >= drempel }
        val laatsteFout = (passief.mapNotNull { it.laatsteFout } + actief.mapNotNull { it.laatsteFout }).maxByOrNull { it.tijdstip }
        val status =
            when {
                verstoord -> ModuleState.DEGRADED
                passief.isEmpty() && actief.isEmpty() -> ModuleState.UNKNOWN
                else -> ModuleState.UP
            }
        return ModuleGezondheidStand(status, laatsteFout)
    }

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

    companion object {
        const val STANDAARD_DREMPEL = 3
    }
}