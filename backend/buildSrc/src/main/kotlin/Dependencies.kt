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
object Dependencies {
    val jsonPath by lazy { "com.jayway.jsonpath:json-path:${Versions.jsonPath}" }
    val kotlinCoroutines by lazy { "org.jetbrains.kotlinx:kotlinx-coroutines-core:${Versions.kotlinCoroutines}" }
    val kotlinCoroutinesReactor by lazy { "org.jetbrains.kotlinx:kotlinx-coroutines-reactor:${Versions.kotlinCoroutines}" }

    val clamAv by lazy { "xyz.capybara:clamav-client:${Versions.clamAvVersion}" }
    val tikaCore by lazy { "org.apache.tika:tika-core:${Versions.apacheTikaVersion}" }

    // De versie komt uit de Spring Boot BOM.
    val caffeine by lazy { "com.github.ben-manes.caffeine:caffeine" }
    val commonsIo by lazy { "commons-io:commons-io:${Versions.commonsIo}" }
    val commonsCodec by lazy { "commons-codec:commons-codec:${Versions.commonsCodec}" }
    val onlinePaymentsSdk by lazy { "com.worldline-solutions:onlinepayments-sdk-java:${Versions.onlinePaymentsSdk}" }
    val apacheCommons by lazy { "org.apache.commons:commons-lang3:${Versions.apacheCommons}" }
    val graphqlJavaExtendedScalars by lazy { "com.graphql-java:graphql-java-extended-scalars:${Versions.graphqlJavaScalars}" }

    val jacksonKotlinModule by lazy { "tools.jackson.module:jackson-module-kotlin" }
    val openFeatureSdk by lazy { "dev.openfeature:sdk:${Versions.openFeatureSdk}" }
    val openFeatureFlagd by lazy { "dev.openfeature.contrib.providers:flagd:${Versions.openFeatureFlagd}" }
    val openFeatureFlagdCore by lazy { "dev.openfeature.contrib.tools:flagd-core" }
    val openFeatureFlagdApi by lazy { "dev.openfeature.contrib.tools:flagd-api" }
    val kotlinLogging by lazy { "io.github.oshai:kotlin-logging-jvm:${Versions.kotlinLogging}" }
    val resilience4jCircuitBreaker by lazy { "io.github.resilience4j:resilience4j-circuitbreaker:${Versions.resilience4j}" }
    val resilience4jBulkhead by lazy { "io.github.resilience4j:resilience4j-bulkhead:${Versions.resilience4j}" }
    val resilience4jReactor by lazy { "io.github.resilience4j:resilience4j-reactor:${Versions.resilience4j}" }
    val springBootStarter by lazy { "org.springframework.boot:spring-boot-starter" }
    val springWebFlux by lazy { "org.springframework.boot:spring-boot-starter-webflux" }
    val springBootWebClient by lazy { "org.springframework.boot:spring-boot-starter-webclient" }
}