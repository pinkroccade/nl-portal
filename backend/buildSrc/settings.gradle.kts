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
pluginManagement {
    repositories {
        // Plugins van buildSrc (kotlin-dsl, spotless) en hun Kotlin-artefacten komen via de Plugin Portal, die
        // doorverwijst naar Maven Central. De mirror uit `repositories {}` in build.gradle.kts dekt die classpath niet.
        // Zelfde mirror als in backend/build.gradle.kts en backend/settings.gradle.kts.
        maven(uri("https://maven-central.storage-download.googleapis.com/maven2/")) {
            // Plugin-markers komen van de Plugin Portal: de kopie op Central heeft andere bytes (verification-metadata).
            content { excludeModuleByRegex(".*", ".*[.]gradle[.]plugin") }
        }
        gradlePluginPortal()
    }
}