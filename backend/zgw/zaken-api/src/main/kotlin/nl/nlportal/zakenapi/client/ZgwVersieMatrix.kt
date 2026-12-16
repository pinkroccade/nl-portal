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
package nl.nlportal.zakenapi.client

import nl.nlportal.core.koppeling.ApiVersieControle

/** De ZGW-componenten waar een zaakbron uit bestaat; de naam komt in de log. */
enum class ZgwComponent {
    /** Zaakregistratiecomponent (Zaken API). */
    ZRC,

    /** Zaaktypecatalogus (Catalogi API). */
    ZTC,

    /** Documentregistratiecomponent (Documenten API). */
    DRC,
}

/**
 * De ondersteuningsmatrix: per ZGW-standaardversie (`zgwVersie` van een bron) de versies van de componenten ZRC, ZTC en DRC waarmee de
 * portal is gebouwd. Een bron met een andere `zgwVersie` weigert het opstarten (zie [ZakenTenantConfiguratie]); een `API-version`-header
 * buiten deze versies wordt gelogd ([apiVersieControle]). Een versie toevoegen gaat volgens het stappenplan op de pagina
 * "Ondersteunde ZGW-versies" in `site/`; een versie zonder echt verschil in contract heeft geen adapter nodig, alleen een regel hier.
 *
 * Versies zijn `major.minor`; de patchversie van een component telt niet mee.
 */
object ZgwVersieMatrix {
    private val matrix: Map<String, Map<ZgwComponent, Set<String>>> =
        mapOf(
            "1.5" to mapOf(ZgwComponent.ZRC to setOf("1.5"), ZgwComponent.ZTC to setOf("1.3"), ZgwComponent.DRC to setOf("1.5")),
        )

    /** De ondersteunde ZGW-versies, voor de melding bij het opstarten. */
    val ondersteundeVersies: List<String> = matrix.keys.sorted()

    fun isOndersteund(zgwVersie: String): Boolean = normaliseer(zgwVersie) in matrix

    /** De ondersteunde componentversies bij [zgwVersie]; leeg als de ZGW-versie niet ondersteund is. */
    fun componentversies(
        zgwVersie: String,
        component: ZgwComponent,
    ): Set<String> = matrix[normaliseer(zgwVersie)]?.get(component).orEmpty()

    /** De controle op de `API-version`-header van [component] voor een bron met [zgwVersie]; `null` bij een niet-ondersteunde versie. */
    fun apiVersieControle(
        zgwVersie: String,
        component: ZgwComponent,
    ): ApiVersieControle? = componentversies(zgwVersie, component).takeIf { it.isNotEmpty() }?.let { ApiVersieControle(component.name, it) }

    /** `1.5.0` is `1.5`: de matrix kent alleen major en minor. */
    private fun normaliseer(zgwVersie: String): String = zgwVersie.split('.').take(2).joinToString(".")
}