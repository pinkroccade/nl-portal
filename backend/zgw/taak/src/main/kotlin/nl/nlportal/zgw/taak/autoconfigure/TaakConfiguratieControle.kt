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
package nl.nlportal.zgw.taak.autoconfigure

import nl.nlportal.core.tenancy.Omgevingstype
import nl.nlportal.core.tenancy.TenantDefinition
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.zgw.taak.tenant.TaakConfiguratie
import nl.nlportal.zgw.taak.tenant.TaakTenantConfiguratie
import org.springframework.beans.factory.InitializingBean

/** Productie en acceptatie nemen geen upload aan zonder virusscan (#866). */
internal fun Omgevingstype.vereistVirusscan() = this == Omgevingstype.PRODUCTIE || this == Omgevingstype.ACCEPTATIE

/**
 * Weigert het opstarten als een tenant `modules.taak` heeft zonder
 * de koppeling `objectenapi` waarlangs de taken lopen: elke aanroep zou dan pas bij het eerste verzoek falen. De melding noemt het OIN en
 * de sleutels in het tenantbestand, nooit een waarde.
 *
 * Weigert ook het opstarten zonder virusscanner als een tenant met `modules.taak` het omgevingstype `productie` of `acceptatie` heeft:
 * de taakmodule is de enige die documenten uploadt, en een upload zonder scan wordt daar niet aangenomen. Zonder taakmodule is er geen eis,
 * en ook niet voor een tenant waarvan de permission-flag van de taakmodule uit staat: die kan niet uploaden ([taakFlagAan]).
 */
class TaakConfiguratieControle(
    private val directory: TenantDirectory,
    private val virusscanAanwezig: () -> Boolean,
    private val taakFlagAan: (TenantDefinition) -> Boolean = { true },
) : InitializingBean {
    override fun afterPropertiesSet() {
        val metTaak = directory.tenants.filter { it.module(TaakConfiguratie::class) != null }
        metTaak.firstOrNull { TaakTenantConfiguratie.KOPPELING !in it.koppelingen }?.let {
            error(
                "Tenant ${it.oin.value} heeft modules.${TaakTenantConfiguratie.NAAM}, maar niet de koppeling koppelingen.${TaakTenantConfiguratie.KOPPELING} " +
                    "waarlangs de taken lopen. Voeg die toe aan het tenantbestand.",
            )
        }
        if (!virusscanAanwezig()) {
            metTaak.firstOrNull { it.omgevingstype.vereistVirusscan() && taakFlagAan(it) }?.let {
                error(
                    "Tenant ${it.oin.value} heeft modules.${TaakTenantConfiguratie.NAAM} en omgevingstype ${it.omgevingstype.waarde}, " +
                        "maar er is geen virusscan geconfigureerd. Zet nl-portal.config.virusscan.clamav.enabled op true en " +
                        "nl-portal.config.virusscan.clamav.properties.host-name op de ClamAV-host: bijlagen bij een taak worden daar niet zonder scan aangenomen.",
                )
            }
        }
    }
}