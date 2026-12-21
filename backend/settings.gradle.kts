/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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
rootProject.name = "backend"

pluginManagement {
    repositories {
        // Zelfde mirror als in build.gradle.kts en buildSrc/settings.gradle.kts: de Plugin Portal
        // verwijst door naar Maven Central, dat gedeelde runner-IP's afknijpt (HTTP 429).
        maven(uri("https://maven-central.storage-download.googleapis.com/maven2/")) {
            // Plugin-markers komen van de Plugin Portal: de kopie op Central heeft andere bytes (verification-metadata).
            // Uitzondering: de KSP-marker. De Plugin Portal heeft die niet zelf maar stuurt een 303 door naar
            // repo.maven.apache.org, dat gedeelde runner-IP's afknijpt; Gradle meldt dan "plugin was not found"
            // (#1413). De mirror levert dezelfde bytes (sha256 gelijk aan verification-metadata).
            content { excludeModuleByRegex("(?!com[.]google[.]devtools[.]ksp$).*", ".*[.]gradle[.]plugin") }
        }
        gradlePluginPortal()
    }
    val kotlinVersion: String =
        providers.gradleProperty("kotlinVersion").get()
    val springBootVersion: String =
        providers.gradleProperty("springBootVersion").get()
    val springDependencyManagementVersion: String =
        providers.gradleProperty("springDependencyManagementVersion").get()
    val benManesVersionsVersion: String =
        providers.gradleProperty("benManesVersionsVersion").get()
    val spotlessVersion: String =
        providers.gradleProperty("spotlessVersion").get()
    val gradleDockerComposeVersion: String =
        providers.gradleProperty("gradleDockerComposeVersion").get()
    val sonarqubeVersion: String =
        providers.gradleProperty("sonarqubeVersion").get()
    val dependencyLicenseVersion: String =
        providers.gradleProperty("dependencyLicenseVersion").get()
    val kspVersion: String =
        providers.gradleProperty("kspVersion").get()
    val pitestPluginVersion: String =
        providers.gradleProperty("pitestPluginVersion").get()

    plugins {
        kotlin("jvm") version kotlinVersion apply false
        kotlin("plugin.spring") version kotlinVersion apply false
        kotlin("plugin.allopen") version kotlinVersion apply false

        id("org.springframework.boot") version springBootVersion apply false
        id("io.spring.dependency-management") version springDependencyManagementVersion apply false
        id("com.github.ben-manes.versions") version benManesVersionsVersion apply false
        id("com.diffplug.spotless") version spotlessVersion apply false
        id("com.avast.gradle.docker-compose") version gradleDockerComposeVersion apply false
        id("org.sonarqube") version sonarqubeVersion apply false
        id("com.github.jk1.dependency-license-report") version dependencyLicenseVersion apply false
        id("info.solidsoft.pitest") version pitestPluginVersion apply false
        id("com.google.devtools.ksp") version kspVersion apply false
    }
}
include(
    "app",
    "core",
    "gradle:license-report",
    "graphql",
    "portal-authentication",
    "machtigingsbereik",
    "bff-authentication",
    "bff-authentication-test",
    "portal-authentication-test",
    "zgw:objectenapi",
    "zgw:catalogi-api",
    "zgw:openklant",
    "form",
    "kvk",
    "haalcentraal-brp",
    "afval",
    "zgw:taak",
    "zgw:documenten-api",
    "zgw:berichten",
    "zgw:besluiten",
    "payment-direct",
    "zgw:zaken-api",
    "zgw:openproduct",
    "zgw:verificatie",
    "zgw:zaken",
    "configuratie-referentie",
    "architecture-test",
)