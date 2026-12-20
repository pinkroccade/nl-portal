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
package nl.nlportal.configuratiereferentie.fixture

import nl.nlportal.core.tenancy.TenantModuleConfiguratie
import java.time.Duration
import kotlin.reflect.KClass

@Target(AnnotationTarget.VALUE_PARAMETER)
annotation class NietErfbaar

enum class Kleur(
    val waarde: String,
) {
    /** De kleur van een tomaat. */
    ROOD("rood"),
    BLAUW("licht-blauw"),
}

/** Een veld met een eigen verwijzing. */
@JvmInline
value class Verwijzing(
    val naam: String,
)

data class Koppeling(
    /** De basis-URL van de bron. */
    val url: String,
)

/** Een geneste klasse. */
data class Nest(
    /** Hoe diep het nest zit. */
    val diepte: Int = 1,
)

/** De tenantwortel van de fixtures. */
data class FixtureWortel(
    /**
     * De naam van de gemeente,
     *   op meerdere regels.
     */
    val naam: String,
    val zonderKdoc: String,
    /** Hoe vaak. */
    val aantal: Int = 3,
    /** Mag ontbreken. */
    val optioneel: String? = null,
    /** De kleur. */
    val kleur: Kleur,
    /** Een nest. */
    val nest: Nest = Nest(),
    /** Een lijst enums. */
    val kleuren: List<Kleur> = emptyList(),
    /** Een map van objecten. */
    val koppelingen: Map<String, Koppeling> = emptyMap(),
    /** Een sleutel van één tenant. */
    @NietErfbaar val sleutel: String? = null,
    /** Een geheimverwijzing. */
    val geheim: Verwijzing? = null,
    /** Een duur. */
    val duur: Duration = Duration.ofMinutes(1),
    /** Een aan/uit-schakelaar. */
    val aan: Boolean = false,
    /** De bijdragen van de modules. */
    val modules: Map<String, Any?> = emptyMap(),
)

/** De instellingen van de voorbeeldmodule. */
data class VoorbeeldModule(
    /** Een veld van de module. */
    val veld: String,
)

class VoorbeeldRegistratie : TenantModuleConfiguratie<VoorbeeldModule> {
    override val naam: String = NAAM
    override val klasse: KClass<VoorbeeldModule> = VoorbeeldModule::class

    companion object {
        const val NAAM = "voorbeeld"
    }
}