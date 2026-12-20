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
package nl.nlportal.app.security

import nl.nlportal.app.TestApplication
import nl.nlportal.core.security.config.SecurityEndpointsConfig
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.TestInstance.Lifecycle.PER_CLASS
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean
import org.springframework.boot.graphql.test.autoconfigure.tester.AutoConfigureHttpGraphQlTester
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.core.io.FileSystemResource
import org.springframework.http.HttpMethod
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.util.AntPathMatcher
import org.springframework.web.reactive.result.method.annotation.RequestMappingHandlerMapping

/**
 * Integration test that DYNAMICALLY discovers ALL REST endpoints registered in the
 * Spring WebFlux context and verifies whether they are correctly secured or public.
 *
 * HOW IT WORKS:
 * 1. Injects RequestMappingHandlerMapping to discover all @RestController/@Controller
 *    endpoints registered at runtime (only those active via @ConditionalOnProperty)
 * 2. Injects SecurityEndpointsConfig to read the configured unsecured URL patterns
 *    (nl-portal.security.endpoints.unsecured in application.yml)
 * 3. Classifies each endpoint as PUBLIC or SECURED by matching its path against:
 *    - Hardcoded-public patterns from OauthSecurityAutoConfiguration:
 *        /graphiql, /graphql, /actuator
 *    - Configured unsecured patterns from SecurityEndpointsConfig (e.g. /api/public)
 *    - All other paths are considered SECURED
 * 4. For SECURED endpoints: asserts HTTP 401 is returned without a JWT token
 * 5. For PUBLIC endpoints: asserts HTTP is NOT 401 without a JWT token
 *
 * NEW ENDPOINTS ARE AUTOMATICALLY TESTED - no manual updates needed.
 * When a new @RestController is added, it is automatically discovered and tested.
 *
 * NOTE: Path variables (e.g. {id}) are replaced with a dummy UUID value so the
 * request reaches the security layer (a 401 before routing means security works).
 **/

@SpringBootTest(classes = [TestApplication::class])
// Dezelfde Spring Boot-annotaties als CorsDefaultIT, zodat deze klassen één testcontext delen.
@AutoConfigureHttpGraphQlTester
@AutoConfigureWebTestClient(timeout = "30000")
@TestInstance(PER_CLASS)
@Tag("integration")
class RestEndpointAuthorizationIT {
    @Autowired
    lateinit var webTestClient: WebTestClient

    /**
     * Zoals de SPA: host van de tenant, Origin en het CSRF-token uit het cookie dat de backend bij het eerste request zet, in cookie en
     * header, zodat een muterend request de beveiligingsketen bereikt.
     */
    private fun client(): WebTestClient {
        val anoniem = webTestClient.mutate().baseUrl("http://localhost").build()
        val token =
            anoniem
                .get()
                .uri("/api/public/sessie")
                .exchange()
                .returnResult(String::class.java)
                .responseCookies["__Host-XSRF-TOKEN"]!!
                .first()
                .value
        return anoniem
            .mutate()
            .defaultHeader("Origin", "http://localhost")
            .defaultCookie("__Host-XSRF-TOKEN", token)
            .defaultHeader("X-XSRF-TOKEN", token)
            .build()
    }

    @Autowired
    lateinit var requestMappingHandlerMapping: RequestMappingHandlerMapping

    @Autowired
    lateinit var securityEndpointsConfig: SecurityEndpointsConfig

    /** De drie categorieën van de routeindeling (ADR 0026): beheer hoort op de managementpoort, niet op de applicatiepoort. */
    private enum class Categorie { PUBLIEK, SESSIE, BEHEER }

    companion object {
        private val BEHEER_PATRONEN = listOf("/actuator", "/actuator/**")
        private val SESSIE_PATRONEN = listOf("/api/**")
        private val PATH_MATCHER = AntPathMatcher()
        private const val DUMMY_UUID = "00000000-0000-0000-0000-000000000001"

        /**
         * Patterns that are always public per OauthSecurityAutoConfiguration,
         * regardless of SecurityEndpointsConfig. These mirror the hardcoded
         * permitAll() rules in the security filter chain.
         */
        private val ALWAYS_PUBLIC_PATTERNS =
            listOf(
                "/graphiql",
                "/graphql",
                "/actuator/health/**",
            )
    }

    // ============================================================
    // Dynamic test: every secured endpoint should return 401
    // ============================================================

    @TestFactory
    fun `all secured REST endpoints should require authentication`(): List<DynamicTest> =
        discoverEndpoints()
            .filter { (_, _, isPublic) -> !isPublic }
            .map { (method, path, _) ->
                DynamicTest.dynamicTest("$method $path should require authentication") {
                    client()
                        .method(method)
                        .uri(path)
                        .exchange()
                        .expectStatus()
                        .isUnauthorized
                }
            }

    // ============================================================
    // Dynamic test: every public endpoint should NOT return 401
    // ============================================================

    @TestFactory
    fun `all public REST endpoints should be accessible without authentication`(): List<DynamicTest> =
        discoverEndpoints()
            .filter { (_, _, isPublic) -> isPublic }
            .map { (method, path, _) ->
                DynamicTest.dynamicTest("$method $path should be accessible without authentication") {
                    client()
                        .method(method)
                        .uri(path)
                        .exchange()
                        .expectStatus()
                        .value { status ->
                            assert(status != 401) {
                                """
                                |PUBLIC ENDPOINT BLOCKED: $method $path
                                |returned 401 Unauthorized without a JWT token!
                                |
                                |This endpoint's path matches a public pattern in SecurityEndpointsConfig
                                |or is a known-public path (graphql, actuator), but it is returning 401.
                                |
                                |Check OauthSecurityAutoConfiguration and nl-portal.security.endpoints.unsecured.
                                """.trimMargin()
                            }
                        }
                }
            }

    // ============================================================
    // Indeling: elke route is publiek, sessie of beheer (#1315)
    // ============================================================

    @Test
    fun `every REST route is classified as public or session`() {
        val nietIngedeeld = routes().filter { it.categorie == null }.map { "${it.method} ${it.path}" }

        assertThat(nietIngedeeld)
            .describedAs("Routes zonder indeling: leg ze vast als publiek (/api/public/**, /graphql) of sessie (/api/**)")
            .isEmpty()
        assertThat(routes()).isNotEmpty()
    }

    @Test
    fun `no REST route is served in the management area on the application port`() {
        val beheer = routes().filter { it.categorie == Categorie.BEHEER }.map { "${it.method} ${it.path}" }

        assertThat(beheer).describedAs("Beheerroutes horen op de managementpoort, niet op de applicatiepoort").isEmpty()
    }

    @Test
    fun `the shipped configuration puts the management area on its own port`() {
        val geleverd =
            YamlPropertiesFactoryBean()
                .apply { setResources(FileSystemResource("src/main/resources/config/application.yml")) }
                .getObject()!!

        assertThat(geleverd.getProperty("management.server.port")).describedAs("managementpoort in de geleverde configuratie").isNotBlank()
    }

    @Test
    fun `the classification catches an unclassified path`() {
        val publiek = ALWAYS_PUBLIC_PATTERNS + "/api/public/**"

        assertThat(classificeer("/intern/iets", publiek)).isNull()
        assertThat(classificeer("/actuator/env", publiek)).isEqualTo(Categorie.BEHEER)
        assertThat(classificeer("/api/public/x", publiek)).isEqualTo(Categorie.PUBLIEK)
        assertThat(classificeer("/api/zaken", publiek)).isEqualTo(Categorie.SESSIE)
    }

    // ============================================================
    // Onbekende paden: geen aanwijzing of een pad bestaat
    // ============================================================

    @Test
    fun `an unknown path without a session answers exactly like an existing protected path`() {
        val beschermd = routes().first { it.categorie == Categorie.SESSIE && it.method == HttpMethod.GET }
        val bestaand = antwoord(HttpMethod.GET, beschermd.path)
        val onbekend = antwoord(HttpMethod.GET, "/dit-pad-bestaat-niet-$DUMMY_UUID")

        assertThat(bestaand.status).isEqualTo(401)
        assertThat(onbekend).isEqualTo(bestaand)
    }

    @Test
    fun `unknown paths in the session and management areas answer 401 without a session`() {
        listOf("/api/bestaat-niet", "/actuator/env", "/actuator/heapdump").forEach { pad ->
            assertThat(antwoord(HttpMethod.GET, pad).status).describedAs("GET $pad").isEqualTo(401)
        }
    }

    @Test
    fun `an unknown path in the public area answers 404, not 401`() {
        assertThat(antwoord(HttpMethod.GET, "/api/public/bestaat-niet").status).isEqualTo(404)
    }

    // ============================================================
    // Endpoint discovery
    // ============================================================

    private data class Route(
        val method: HttpMethod,
        val path: String,
        val categorie: Categorie?,
    )

    private data class Antwoord(
        val status: Int,
        val body: String,
        val wwwAuthenticate: String?,
        val contentType: String?,
    )

    private fun antwoord(
        method: HttpMethod,
        pad: String,
    ): Antwoord {
        val resultaat =
            client()
                .method(method)
                .uri(pad)
                .exchange()
                .returnResult(String::class.java)
        return Antwoord(
            resultaat.status.value(),
            resultaat.responseBody
                .collectList()
                .block()
                ?.joinToString("") ?: "",
            resultaat.responseHeaders.getFirst("WWW-Authenticate"),
            resultaat.responseHeaders.contentType?.toString(),
        )
    }

    private fun routes(): List<Route> =
        requestMappingHandlerMapping.handlerMethods
            .flatMap { (info, _) -> resolveEndpoints(info) }
            .distinctBy { (method, path) -> "$method $path" }
            .map { (method, path) -> Route(method, path, classificeer(path, ALWAYS_PUBLIC_PATTERNS + securityEndpointsConfig.unsecured)) }

    private fun classificeer(
        path: String,
        publicPatterns: List<String>,
    ): Categorie? =
        when {
            isPublic(path, publicPatterns) -> Categorie.PUBLIEK
            BEHEER_PATRONEN.any { PATH_MATCHER.match(it, path) } -> Categorie.BEHEER
            SESSIE_PATRONEN.any { PATH_MATCHER.match(it, path) } -> Categorie.SESSIE
            else -> null
        }

    /**
     * Returns all registered REST endpoint combinations as triples of
     * (HttpMethod, resolvedPath, isPublic), based on [routes].
     *
     * - Path variables like {id} and {documentId} are replaced with a dummy UUID
     *   so requests can be issued without needing real routing knowledge.
     * - Each (method, pattern) combination produces one entry.
     * - Methods with no explicit HTTP method mapping are skipped (e.g. OPTIONS catch-alls).
     */
    private fun discoverEndpoints(): List<Triple<HttpMethod, String, Boolean>> =
        routes()
            .map { Triple(it.method, it.path, it.categorie == Categorie.PUBLIEK) }
            .sortedWith(compareBy({ it.third }, { it.first.name() }, { it.second }))

    private fun resolveEndpoints(mappingInfo: org.springframework.web.reactive.result.method.RequestMappingInfo): List<Pair<HttpMethod, String>> {
        // In Spring WebFlux, RequestMappingInfo only has getPatternsCondition() (no getPathPatternsCondition).
        // getPatternsCondition() returns a PatternsRequestCondition whose getPatterns() gives Set<PathPattern>.
        // Each PathPattern exposes its string form via patternString.
        val patterns =
            mappingInfo.patternsCondition
                .patterns
                .map { it.patternString }
                .ifEmpty { return emptyList() }

        val methods =
            mappingInfo.methodsCondition.methods
                .mapNotNull { runCatching { HttpMethod.valueOf(it.name) }.getOrNull() }
                .ifEmpty { return emptyList() } // skip mappings with no explicit HTTP method

        return patterns.flatMap { pattern ->
            val path = pattern.replace(Regex("\\{[^}]+}"), DUMMY_UUID)
            methods.map { method -> Pair(method, path) }
        }
    }

    private fun isPublic(
        path: String,
        publicPatterns: List<String>,
    ): Boolean = publicPatterns.any { pattern -> PATH_MATCHER.match(pattern, path) }
}