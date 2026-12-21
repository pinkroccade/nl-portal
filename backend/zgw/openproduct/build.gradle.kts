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
import org.springframework.boot.gradle.tasks.bundling.BootJar
plugins {
    kotlin("jvm")
    id("com.google.devtools.ksp")
}

dependencies {
    api(project(":graphql"))
    api(project(":portal-authentication"))
    api(project(":machtigingsbereik"))
    api(project(":zgw:zaken-api"))
    api(project(":zgw:taak"))
    api(project(":zgw:documenten-api"))

    implementation(Dependencies.jsonPath)
    api("com.github.wnameless.json:json-flattener:0.18.6")
    implementation(Dependencies.kotlinCoroutines)
    implementation(Dependencies.kotlinCoroutinesReactor)
    implementation("org.springframework.data:spring-data-commons")

    testImplementation(testFixtures(project(":core")))
    testImplementation(testFixtures(project(":zgw:zaken-api")))
    testImplementation(project(":portal-authentication-test"))
    testImplementation(project(":bff-authentication-test"))
    testImplementation(TestDependencies.springBootTest)
    testImplementation(TestDependencies.springBootWebClientTest)
    testImplementation(TestDependencies.springBootTestWebClient)
    testImplementation(TestDependencies.springGraphQLTest)
    testImplementation(TestDependencies.springSecurityTest)
    testImplementation(TestDependencies.kotlinCoroutines)
    testImplementation(testFixtures(project(":core")))
    testImplementation(TestDependencies.kotlinTest)
    testImplementation(TestDependencies.mockitoKotlin)
    testImplementation(TestDependencies.okHttpMockWebserver)
    testImplementation(TestDependencies.okHttp)
}

val jar: Jar by tasks
val bootJar: BootJar by tasks
bootJar.enabled = false
jar.enabled = true

apply(from = "${rootProject.projectDir}/gradle/configuratie-referentie.gradle.kts")