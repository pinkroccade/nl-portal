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
dependencies {
    add("ksp", project(":configuratie-referentie"))
}

// De faalregel staat centraal aan: een constructorveld van een configuratieklasse zonder KDoc laat de build van elke module falen.
// KspExtension is in dit script niet te importeren; arg(String, String) bereiken we via de extensie op naam. Volgorde: de module past dit
// script toe na zijn plugins { id("com.google.devtools.ksp") }, anders bestaat de extensie nog niet. Ontbreekt de extensie of de methode,
// dan faalt de build hard, zodat de regel niet stil uitvalt.
val kspExtensie =
    extensions.findByName("ksp")
        ?: throw GradleException("configuratie-referentie.gradle.kts: de ksp-extensie ontbreekt in ${project.path}; pas dit script toe na de KSP-plugin")
val kspArg =
    kspExtensie.javaClass.methods.firstOrNull { it.name == "arg" && it.parameterTypes.contentEquals(arrayOf(String::class.java, String::class.java)) }
        ?: throw GradleException("configuratie-referentie.gradle.kts: KspExtension.arg(String, String) bestaat niet meer in ${project.path}; de faalregel referentie.kdocVerplicht zou stil uitvallen")
kspArg.invoke(kspExtensie, "referentie.kdocVerplicht", "true")

// De processoruitvoer is build-tooling: ze blijft in de build-map (generated/ksp/main/resources) en gaat niet in de jar en dus niet
// in de applicatie. :app leest ze daar (taken generateConfiguratieReferentie en test).
tasks.named<Jar>("jar") {
    exclude("META-INF/nl-portal/**")
}