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
package nl.nlportal.openklant.tenant

import nl.nlportal.core.tenancy.ModuleContext
import nl.nlportal.core.tenancy.ModuleOvertreding
import nl.nlportal.core.tenancy.TenantModuleConfiguratie

/**
 * De OpenKlant-instellingen van een tenant, in het tenantbestand onder `modules.openklant`. De verbinding met de Klantinteracties API
 * is de koppeling `openklant` onder `koppelingen` (URL en token); hier staat alleen hoe OpenKlant voor deze gemeente is ingericht.
 */
data class OpenKlantConfiguratie(
    /** De referentie waaronder digitale adressen van het portaal in OpenKlant staan; zonder referentie filtert het portaal er niet op. */
    val digitaleAdressenReferentie: String? = null,
    /** Het codeRegister waaronder een zaak of product als onderwerpobject van een klantcontact is vastgelegd. */
    val klantContactCodeRegister: KlantContactCodeRegister? = null,
) {
    data class KlantContactCodeRegister(
        /** Het codeRegister van een zaak als onderwerpobject van een klantcontact; weglaten geeft geen codeRegister bij zaken. */
        val zaak: String? = null,
        /** Het codeRegister van een product als onderwerpobject van een klantcontact; weglaten geeft geen codeRegister bij producten. */
        val product: String? = null,
    )
}

/** Draagt [OpenKlantConfiguratie] bij aan het tenantbestand (T5-haakpunt). */
class OpenKlantTenantConfiguratie : TenantModuleConfiguratie<OpenKlantConfiguratie> {
    override val naam = NAAM
    override val klasse = OpenKlantConfiguratie::class

    /** `modules.openklant` zonder de koppeling `openklant` weigert het laden van het tenantbestand: de klantinteracties lopen via die koppeling. */
    override fun valideer(
        configuratie: OpenKlantConfiguratie,
        context: ModuleContext,
    ): List<ModuleOvertreding> =
        if (KOPPELING in context.koppelingen) {
            emptyList()
        } else {
            listOf(ModuleOvertreding("digitaleAdressenReferentie", "vereist de koppeling '$KOPPELING' onder koppelingen"))
        }

    companion object {
        /** De koppeling waarlangs de klantinteracties lopen. */
        const val KOPPELING = "openklant"

        /** De sleutel onder `modules`. */
        const val NAAM = "openklant"
    }
}