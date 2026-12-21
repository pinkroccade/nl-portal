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

import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage
import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackages
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

/**
 * Geen runtime-afhankelijkheid van `:configuratie-referentie` (#1420, ADR 0038 besluit 6).
 *
 * De module is build-tooling (KSP-processor) en hoort niet in de runtime of de bootJar. Hij staat in laag `kern`, dus de
 * laagregels houden niemand tegen. Deze regel laat alleen de module zelf en de tooling van `:app` (pakket `nl.nlportal.app..`) zijn
 * klassen gebruiken. Grens: ArchUnit ziet bytecode, geen Gradle-configuraties; een module die hem als `implementation` declareert
 * zonder een klasse te gebruiken, valt hier niet onder. Gebruik daarvoor in Gradle alleen `ksp`.
 */
class ConfiguratieReferentieRegels(
    private val modulePakket: String = "nl.nlportal.configuratiereferentie..",
    private val vrijgesteldePakketten: Array<String> = arrayOf("nl.nlportal.app.."),
) {
    fun geenRuntimeafhankelijkheid(): ArchRule =
        noClasses()
            .that(resideOutsideOfPackages(modulePakket, *vrijgesteldePakketten))
            .should()
            .dependOnClassesThat(resideInAnyPackage(modulePakket))
            .allowEmptyShould(true)
            .because(
                "[N-CG-5LAGEN] :configuratie-referentie is build-tooling en komt niet in de runtime of bootJar (ADR 0038 besluit 6). " +
                    "Gebruik hem alleen via ksp; de generator staat in de source set tooling van :app",
            )

    companion object {
        val production = ConfiguratieReferentieRegels()
    }
}