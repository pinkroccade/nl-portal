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
package nl.nlportal.architecture

import com.tngtech.archunit.base.DescribedPredicate
import com.tngtech.archunit.core.domain.JavaClass
import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage
import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackages
import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

/** Een toegestane `@ConfigurationProperties`-klasse: [klasse] is de volledige naam, [reden] waarom hij runtimebreed mag blijven, [ticket] waar dat wordt opgelost of vastgelegd. */
data class Vermelding(
    val klasse: String,
    val reden: String,
    val ticket: String,
) {
    init {
        require(reden.isNotBlank()) { "vermelding $klasse mist een reden" }
        require(ticket.isNotBlank()) { "vermelding $klasse mist een ticket" }
    }
}

/**
 * Geen runtimebrede `@ConfigurationProperties` in feature-modules (#847, principe P-07; ADR 0021, "Stand van de runtime").
 *
 * Een runtime bedient meerdere tenants. Een instelling die per gemeente kan verschillen hoort in het tenantregister, niet in een
 * `@ConfigurationProperties`-klasse die voor alle tenants gelijk is. Alles behalve `core`, `bff-authentication` en `app` valt
 * onder de regel. Wat runtimebreed hoort te zijn (cel-infrastructuur) of nog wacht op een ticket, staat op de [allowlist]
 * met reden en ticket; een vermelding waarvan de klasse is verdwenen of de annotatie kwijt is, laat de test falen
 * ([verouderdeVermeldingen], ratchet).
 */
class ConfiguratiePropertiesRegels(
    private val vrijgesteldePakketten: Array<String> = arrayOf("nl.nlportal.core..", "nl.nlportal.bff..", "nl.nlportal.app.."),
    val allowlist: List<Vermelding> = emptyList(),
) {
    private val opAllowlist = allowlist.map { it.klasse }.toSet()

    /** Geen `@ConfigurationProperties`-klasse buiten de vrijgestelde pakketten, tenzij op de allowlist. */
    fun geenRuntimebredeConfiguratie(): ArchRule =
        noClasses()
            .that(resideOutsideOfPackages(*vrijgesteldePakketten))
            .and(DescribedPredicate.describe("are not on the allowlist") { klasse: JavaClass -> klasse.name !in opAllowlist })
            .should()
            .beAnnotatedWith(CONFIGURATION_PROPERTIES)
            .allowEmptyShould(true)
            .because(
                "een runtimebrede instelling geldt voor alle tenants; wat per gemeente verschilt hoort in het tenantregister. " +
                    "Cel-infrastructuur of een open uitzondering komt met reden en ticket op de allowlist (P-07)",
            )

    /** De vermeldingen waarvan de klasse niet meer bestaat, de annotatie niet meer draagt of onder een vrijgesteld pakket valt: die horen van de allowlist af (ratchet). */
    fun verouderdeVermeldingen(classes: JavaClasses): List<Vermelding> =
        allowlist.filter { vermelding ->
            val klasse = classes.firstOrNull { it.name == vermelding.klasse }
            klasse == null || !klasse.isAnnotatedWith(CONFIGURATION_PROPERTIES) || resideInAnyPackage(*vrijgesteldePakketten).test(klasse)
        }

    companion object {
        private const val CONFIGURATION_PROPERTIES = "org.springframework.boot.context.properties.ConfigurationProperties"

        /** De regels voor de echte code, met de open uitzonderingen op de allowlist. */
        val production =
            ConfiguratiePropertiesRegels(
                allowlist =
                    listOf(
                        Vermelding(
                            "nl.nlportal.machtigingsbereik.MachtigingsbereikConfig",
                            "het machtigingsbereik verschilt per gemeente; wordt per tenant en fail-closed (tijdelijk runtimebreed)",
                            "#845",
                        ),
                        Vermelding(
                            "nl.nlportal.form.autoconfigure.FormConfig",
                            "het objecttype van formulierdefinities verschilt per gemeente; wordt per tenant (tijdelijk runtimebreed)",
                            "#865",
                        ),
                        Vermelding(
                            "nl.nlportal.documentenapi.client.ClamAVVirusScanConfig",
                            "ClamAV is cel-infrastructuur: de virusscanner is een voorziening van de runtime, geen keuze per tenant",
                            "#866",
                        ),
                    ),
            )
    }
}