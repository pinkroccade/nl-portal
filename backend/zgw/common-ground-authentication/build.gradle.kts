/*
 * Copyright 2015-2023 Den Haag, Ritense, the Netherlands.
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
}

dependencies {
    implementation(kotlin("stdlib-jdk8"))
    api(project(":core"))
    api(project(":portal-authentication"))

    // BFF (ADR 0022): sessies en pre-auth-sessies in Redis. Alleen Spring Session en Lettuce, geen JDBC- of andere store.
    implementation("org.springframework.boot:spring-boot-starter-session-data-redis")
    implementation("org.springframework.boot:spring-boot-starter-data-redis-reactive")
    implementation("io.micrometer:context-propagation")
    implementation("io.micrometer:micrometer-core")
    implementation(Dependencies.kotlinCoroutinesReactor)

    testImplementation(TestDependencies.springBootTest)
    testImplementation(TestDependencies.springBootWebClientTest)
    testImplementation(TestDependencies.springBootTestWebClient)
    testImplementation(TestDependencies.springSecurityTest)
    testImplementation(TestDependencies.kotlinTest)
    testImplementation(TestDependencies.mockitoKotlin)
    testImplementation(TestDependencies.okHttpMockWebserver)
    testImplementation(project(":zgw:common-ground-authentication-test"))
    testImplementation(TestDependencies.mockOauth2Server)
    testImplementation(TestDependencies.assertJCore)
    testImplementation(TestDependencies.kotlinCoroutines)
    testImplementation(TestDependencies.testcontainers)
    testImplementation(project(":graphql"))
}

val jar: Jar by tasks
val bootJar: org.springframework.boot.gradle.tasks.bundling.BootJar by tasks
bootJar.enabled = false
jar.enabled = true