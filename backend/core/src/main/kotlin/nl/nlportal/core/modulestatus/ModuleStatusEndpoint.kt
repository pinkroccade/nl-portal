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

import nl.nlportal.core.modulegate.ModuleBeoordeling
import nl.nlportal.core.modulegate.ModuleGate
import org.springframework.boot.actuate.endpoint.annotation.Endpoint
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation

/** Beheerendpoint `/actuator/modulestatus`: gedetailleerde status per module en API. Alleen op de beheerpoort. */
@Endpoint(id = "modulestatus")
class ModuleStatusEndpoint(
    private val registry: ModuleStatusRegistry,
    private val moduleGate: ModuleGate,
) {
    /**
     * The status of every module, with for a module on the gate the matrix over all tenants (configured, flag, usable). A module on the gate
     * counts as on when at least one tenant can use it.
     */
    @ReadOperation
    fun modules(): List<ModuleStatus> {
        val matrix = moduleGate.matrix().groupBy { it.module }
        val aan = matrix.mapValues { (_, rijen) -> rijen.any { it.bruikbaar } }
        return registry.snapshot(aan).map { status ->
            val rijen = matrix[status.module].orEmpty().map { rij(it) }
            status.copy(status = samenvatting(status, rijen), tenants = rijen)
        }
    }

    /** One matrix row: configured, flag, usable, and for a usable module its health and last error (active check and real calls together). */
    private fun rij(beoordeling: ModuleBeoordeling): TenantModuleStatus {
        val stand =
            moduleGate.flag(beoordeling.module)?.takeIf { beoordeling.bruikbaar }?.let { registry.gezondheid(beoordeling.oin, it.bronnen, it.koppelingen) }
        val gezondheid =
            when {
                !beoordeling.geconfigureerd -> ModuleState.NOT_CONFIGURED
                !beoordeling.flag -> ModuleState.DISABLED
                else -> stand?.status ?: ModuleState.UNKNOWN
            }
        return TenantModuleStatus(beoordeling.oin.value, beoordeling.geconfigureerd, beoordeling.flag, beoordeling.bruikbaar, gezondheid, stand?.laatsteFout)
    }

    /** A module without traffic is no longer unknown once the active check measured it: up when a usable tenant is up, degraded when all measured ones are not. */
    private fun samenvatting(
        status: ModuleStatus,
        rijen: List<TenantModuleStatus>,
    ): ModuleState {
        if (status.status != ModuleState.UNKNOWN) return status.status
        val gemeten = rijen.filter { it.bruikbaar && it.gezondheid != ModuleState.UNKNOWN }
        return when {
            gemeten.any { it.gezondheid == ModuleState.UP } -> ModuleState.UP
            gemeten.isNotEmpty() -> ModuleState.DEGRADED
            else -> ModuleState.UNKNOWN
        }
    }
}