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
package nl.nlportal.machtigingsbereik

import nl.nlportal.core.tenancy.TenantContext
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.domain.Vertegenwoordigde
import java.util.UUID

/**
 * Het machtigingsbereik van de ingelogde gebruiker, per tenant uit het tenantbestand (`modules.machtigingsbereik`).
 *
 * - Een burger die voor zichzelf handelt: [Bereik.Onbeperkt].
 * - Een bedrijf: de typen van de bereiken uit het token die de tenant kent; het bereik dat de tenant als "alle machtigingen"
 *   aanwijst geeft [Bereik.Onbeperkt]. Is er geen bereik in het token of kent de tenant er geen van, dan [Bereik.GEEN]
 *   (deny-by-default).
 */
fun interface Machtigingsbereik {
    /** Leest de tenant uit de coroutinecontext; zonder tenant volgt een fout, nooit een standaardtenant. */
    suspend fun voor(authenticatie: PortalAuthentication): Bereik
}

class TenantMachtigingsbereik(
    private val tenantDirectory: TenantDirectory,
) : Machtigingsbereik {
    override suspend fun voor(authenticatie: PortalAuthentication): Bereik {
        if (authenticatie.identiteit.vertegenwoordigde !is Vertegenwoordigde.Bedrijf) return Bereik.Onbeperkt

        val tenant = tenantDirectory.forOin(TenantContext.current()) ?: return Bereik.GEEN
        val configuratie = tenant.module(MachtigingsbereikConfiguratie::class) ?: return Bereik.GEEN
        val inToken =
            authenticatie.identiteit.machtigingsbereikUuids
                .orEmpty()
                .toSet()

        val alle = configuratie.alleMachtigingenUuid?.let(UUID::fromString)
        if (alle != null && alle in inToken) return Bereik.Onbeperkt

        val bereiken = configuratie.bereiken.filter { UUID.fromString(it.uuid) in inToken }
        return Bereik.Beperkt(
            zaaktypen = bereiken.flatMap { it.zaaktypen }.mapTo(mutableSetOf(), UUID::fromString),
            taaktypen = bereiken.flatMapTo(mutableSetOf()) { it.taaktypen },
            producttypen = bereiken.flatMap { it.producttypen }.mapTo(mutableSetOf(), UUID::fromString),
            zaaktypenPerBron =
                bereiken
                    .flatMap { it.zaaktypenPerBron.entries }
                    .groupBy({ it.key }, { it.value })
                    .mapValues { (_, lijsten) -> lijsten.flatten().mapTo(mutableSetOf(), UUID::fromString) },
        )
    }
}