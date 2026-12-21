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
package nl.nlportal.afval.tenant

import nl.nlportal.afval.AfvalKoppeling
import nl.nlportal.core.tenancy.ModuleOvertreding
import nl.nlportal.core.tenancy.TenantModuleConfiguratie
import java.net.URI
import kotlin.reflect.KClass

/**
 * De afvalinstellingen van een tenant, in het tenantbestand onder `modules.afval`. Het blok is optioneel: de module is
 * bruikbaar met alleen de koppeling `afval` (ADR 0021, 0026). De verbinding met Diftar staat onder `koppelingen.afval`;
 * hier staat alleen wat het portaal aan de burger toont.
 */
data class AfvalConfiguratie(
    /**
     * De pagina van de gemeente waar de burger terechtkan met een vraag over haar afval (ticket #1003, #933): het portaal
     * linkt ernaar als het overzicht mogelijk onvolledig is. Een absolute https-URL; de browser volgt de link, dus ook in
     * ontwikkeling is alleen https geldig.
     */
    val contactUrl: String? = null,
)

/** Registratie van [AfvalConfiguratie] onder `modules.afval` (ServiceLoader, zie `META-INF/services`). */
class AfvalTenantConfiguratie : TenantModuleConfiguratie<AfvalConfiguratie> {
    override val naam: String = NAAM
    override val klasse: KClass<AfvalConfiguratie> = AfvalConfiguratie::class

    /**
     * Afval vraagt om een gemeentecode zodra de module voor de tenant aan kan: de koppeling `afval` of het blok `modules.afval`. De
     * service vergelijkt de gemeente van inschrijving uit de BRP ermee voor elke call naar Diftar; zonder gemeentecode weigert de
     * tenantvalidatie (fail-closed, #1042).
     */
    override fun vereistGemeentecode(
        koppelingen: Set<String>,
        configuratie: AfvalConfiguratie?,
    ): Boolean = configuratie != null || AfvalKoppeling.NAAM in koppelingen

    override fun valideer(
        configuratie: AfvalConfiguratie,
    ): List<ModuleOvertreding> =
        buildList {
            val url = configuratie.contactUrl ?: return@buildList
            val uri = runCatching { URI(url) }.getOrNull()
            val geldig =
                uri != null &&
                    uri.scheme?.lowercase() == "https" &&
                    !uri.host.isNullOrBlank() &&
                    uri.userInfo == null
            // Het bericht noemt de waarde niet: een URL kan gegevens bevatten die niet in een foutmelding horen.
            if (!geldig) add(ModuleOvertreding("contactUrl", "moet een absolute https-URL zijn met een host en zonder gebruikersgegevens"))
        }

    companion object {
        /** De sleutel onder `modules`. */
        const val NAAM = "afval"
    }
}