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
object Versions {
    const val archUnit = "1.4.1"
    const val jsonPath = "2.10.0"
    const val kotlinCoroutines = "1.10.2"
    const val apacheTikaVersion = "3.3.0"
    const val clamAvVersion = "2.1.2"
    const val apacheCommons = "3.20.0"
    const val commonsIo = "2.21.0"
    const val commonsCodec = "1.22.0"
    const val onlinePaymentsSdk = "11.1.0" // Worldline Direct SDK (payment-direct)
    const val graphqlJavaScalars = "24.0"
    const val kotlinLogging = "7.0.13"
    const val openFeatureSdk = "1.23.0"
    const val openFeatureFlagd = "0.15.0"
    const val openFeatureFlagdCore = "3.0.0"
    const val openFeatureFlagdApi = "1.0.0"
    const val httpCore5 = "5.5" // override Boot 4.2.0 BOM (5.4.4), CVE-2026-54399/-54428 fix
    const val netty = "4.2.21.Final" // override Boot 4.2.0 BOM (4.2.20.Final), CVE-2026-44891/-55831/-55833 fix
    const val grpc = "1.86.0" // override grpc 1.84.1 pulled in by the flagd provider, CVE-2026-45674 e.a. fix (#230-#272); grpc-netty-shaded zelf is uitgesloten (#323)
    const val resilience4j = "2.3.0" // limiet en circuit breaker per tenant en koppeling (epic #499, #507)
    const val guava = "33.7.2-jre" // override guava 33.6.0 pulled in by the flagd provider (grpc), GHSA-xxph-c9ww-hj94 fix
    const val graphqlJava = "26.2" // override graphql-java 26.1 uit de Spring Boot-BOM: bundelt guava 32.1.2-jre, GHSA-xxph-c9ww-hj94
    const val bouncyCastle = "1.87" // minimumversie voor bcprov-jdk18on (niet in de Boot-BOM; nu alleen via mock-oauth2-server in tests), CVE-2026-8763 fix
    const val jackson = "3.3.0" // override Boot 4.2.0's jackson-bom (3.1.8), GHSA-q4xh-88c3-wmh7/-p6pp-m3f8-5c89/-gx83-3vf8-gh7j/-7hhh-6rmp-j9qf/-cxp5-3px4-pw24/-wv8q-qhhj-9h54/-wjgm-6hv5-3cvf fix

    // Test versions
    const val hamcrest = "3.0"
    const val mockitoKotlin = "6.1.0"
    const val okHttp3 = "5.2.0"
    const val mockOauth2Server = "7.0.1"
}