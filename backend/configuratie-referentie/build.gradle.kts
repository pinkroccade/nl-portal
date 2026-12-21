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
plugins {
    kotlin("jvm")
    id("com.google.devtools.ksp")
}

val jar: Jar by tasks
val bootJar: org.springframework.boot.gradle.tasks.bundling.BootJar by tasks

bootJar.enabled = false
jar.enabled = true

// Build-tooling: de KSP-processor (ADR 0038) en de samenvoeging tot referentie.json. Geen Spring-applicatie.
tasks.named("resolveMainClassName") { enabled = false }

val kspVersion = providers.gradleProperty("kspVersion").get()

dependencies {
    // De processor draait in de KSP-runtime van de module die hem gebruikt; de API komt daar vandaan.
    compileOnly("com.google.devtools.ksp:symbol-processing-api:$kspVersion")
    implementation("tools.jackson.core:jackson-databind")

    testImplementation("com.google.devtools.ksp:symbol-processing-api:$kspVersion")
    testImplementation(TestDependencies.junitJupiterTest)
    testImplementation(TestDependencies.assertJCore)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// De processor test zichzelf: kspTest draait hem over de fixtureklassen in src/test en zet de uitvoer op het testklassenpad.

dependencies {
    add("kspTest", project(":configuratie-referentie"))
}

ksp {
    arg("referentie.wortels", "nl.nlportal.configuratiereferentie.fixture.FixtureWortel")
}
// De processor draait in de KSP-compiler en niet in de testJVM, dus JaCoCo meet hem niet; ReferentieProcessorTest toetst hem wel
// (kspTest op fixtureklassen). Zonder deze uitzondering telt Sonar hem als ongedekt.
sonar {
    properties {
        property("sonar.coverage.exclusions", "**/ReferentieProcessor.kt")
    }
}