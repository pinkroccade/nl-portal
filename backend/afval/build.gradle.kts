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

val isLib = true

dependencies {
    implementation(project(":core"))
    implementation(project(":haalcentraal-brp"))
    implementation(Dependencies.kotlinCoroutines)
    implementation(Dependencies.kotlinCoroutinesReactor)

    testImplementation(testFixtures(project(":core")))
    testImplementation(project(":portal-authentication-test"))
    testImplementation(project(":bff-authentication-test"))
    testImplementation(TestDependencies.springBootTest)
    testImplementation(TestDependencies.springBootTestWebClient)
    testImplementation(TestDependencies.springGraphQLTest)
    testImplementation(TestDependencies.springSecurityTest)
    testImplementation(TestDependencies.kotlinCoroutines)
    testImplementation(TestDependencies.mockitoKotlin)
    testImplementation(TestDependencies.okHttp)
    testImplementation(TestDependencies.okHttpMockWebserver)
}

val jar: Jar by tasks
val bootJar: org.springframework.boot.gradle.tasks.bundling.BootJar by tasks
bootJar.enabled = false
jar.enabled = true

apply(from = "${rootProject.projectDir}/gradle/configuratie-referentie.gradle.kts")