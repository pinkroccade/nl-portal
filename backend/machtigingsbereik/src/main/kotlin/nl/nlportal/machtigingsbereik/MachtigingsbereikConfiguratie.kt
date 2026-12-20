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

import nl.nlportal.core.tenancy.ModuleOvertreding
import nl.nlportal.core.tenancy.NietErfbaar
import nl.nlportal.core.tenancy.TenantModuleConfiguratie
import java.util.UUID

/**
 * Het machtigingsbereik van een tenant, onder `modules.machtigingsbereik` in het tenantbestand: welke zaak-, taak- en producttypen
 * een bedrijf (een gemachtigde) mag zien, per bereik dat het inlogmiddel in het token meegeeft. Zonder deze module of zonder
 * passend bereik ziet een bedrijf niets (deny-by-default); een burger die voor zichzelf handelt valt hier buiten.
 *
 * Alles hoort bij de gemeente en komt nooit uit `base.yaml` ([NietErfbaar]).
 */
data class MachtigingsbereikConfiguratie(
    /** Het bereik-UUID dat in het token betekent dat het bedrijf alles mag zien. */
    @NietErfbaar val alleMachtigingenUuid: String? = null,
    /** De bereiken die deze tenant kent. */
    @NietErfbaar val bereiken: List<BereikConfiguratie> = emptyList(),
)

/**
 * Eén bereik: de typen die een bedrijf met dit bereik in het token mag zien. Een lege lijst betekent dat dat soort type niet
 * is toegestaan. UUID's staan als tekst; de validatie bij het opstarten garandeert dat het UUID's zijn.
 */
data class BereikConfiguratie(
    /** Het bereik-UUID dat het inlogmiddel in het token meegeeft; elk bereik heeft een eigen UUID, anders dan [MachtigingsbereikConfiguratie.alleMachtigingenUuid]. */
    val uuid: String,
    /** Een herkenbare naam voor de beheerder; het portaal gebruikt hem nergens anders voor, maar hij mag niet leeg zijn. */
    val naam: String,
    /** UUID's van de zaaktypen die een bedrijf met dit bereik mag zien, voor de hoofdbron; weglaten betekent geen zaaktypen. */
    val zaaktypen: List<String> = emptyList(),
    /** De taaktypen die een bedrijf met dit bereik mag zien: het portaal vergelijkt ze met de eigenaar van de taak; weglaten betekent geen taken. */
    val taaktypen: List<String> = emptyList(),
    /** UUID's van de producttypen die een bedrijf met dit bereik mag zien; weglaten betekent geen producten. */
    val producttypen: List<String> = emptyList(),
    /** Per bronsleutel (`modules.zaken.bronnen`) de zaaktypen van die leesbron; `zaaktypen` geldt alleen voor de hoofdbron (ZB-M1). */
    val zaaktypenPerBron: Map<String, List<String>> = emptyMap(),
)

/** Draagt [MachtigingsbereikConfiguratie] bij aan het tenantbestand; geregistreerd via `META-INF/services`. */
class MachtigingsbereikTenantConfiguratie : TenantModuleConfiguratie<MachtigingsbereikConfiguratie> {
    override val naam = NAAM
    override val klasse = MachtigingsbereikConfiguratie::class

    /** De meldingen noemen het pad en de regel, nooit de waarde. */
    override fun valideer(configuratie: MachtigingsbereikConfiguratie): List<ModuleOvertreding> =
        buildList {
            configuratie.alleMachtigingenUuid?.let { if (!isUuid(it)) add(ModuleOvertreding("alleMachtigingenUuid", GEEN_UUID)) }
            val uuids = mutableSetOf<String>()
            configuratie.bereiken.forEachIndexed { index, bereik ->
                val pad = "bereiken[$index]"
                if (!isUuid(bereik.uuid)) {
                    add(ModuleOvertreding("$pad.uuid", GEEN_UUID))
                } else if (!uuids.add(bereik.uuid.lowercase())) {
                    add(ModuleOvertreding("$pad.uuid", "komt vaker voor"))
                }
                if (bereik.naam.isBlank()) add(ModuleOvertreding("$pad.naam", "is leeg"))
                bereik.zaaktypen.forEachIndexed { i, waarde -> if (!isUuid(waarde)) add(ModuleOvertreding("$pad.zaaktypen[$i]", GEEN_UUID)) }
                bereik.producttypen.forEachIndexed { i, waarde -> if (!isUuid(waarde)) add(ModuleOvertreding("$pad.producttypen[$i]", GEEN_UUID)) }
                bereik.zaaktypenPerBron.forEach { (bron, typen) ->
                    if (bron.isBlank()) add(ModuleOvertreding("$pad.zaaktypenPerBron", "bevat een lege bronsleutel"))
                    typen.forEachIndexed { i, waarde -> if (!isUuid(waarde)) add(ModuleOvertreding("$pad.zaaktypenPerBron.$bron[$i]", GEEN_UUID)) }
                }
                bereik.taaktypen.forEachIndexed { i, waarde -> if (waarde.isBlank()) add(ModuleOvertreding("$pad.taaktypen[$i]", "is leeg")) }
            }
            if (configuratie.alleMachtigingenUuid?.lowercase() in uuids) {
                add(ModuleOvertreding("alleMachtigingenUuid", "is ook als bereik gedefinieerd"))
            }
        }

    /** `UUID.fromString` accepteert ook korte vormen (`1-1-1-1-1`); een type-ID is de volledige vorm. */
    private fun isUuid(waarde: String) = runCatching { UUID.fromString(waarde).toString() == waarde.lowercase() }.getOrDefault(false)

    companion object {
        /** De sleutel onder `modules`. */
        const val NAAM = "machtigingsbereik"
        private const val GEEN_UUID = "is geen geldige UUID"
    }
}