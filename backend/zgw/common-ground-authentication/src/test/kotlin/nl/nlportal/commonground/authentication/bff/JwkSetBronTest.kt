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
package nl.nlportal.commonground.authentication.bff

import com.nimbusds.jose.JOSEObjectType
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.security.oauth2.client.registration.ClientRegistration
import org.springframework.security.oauth2.core.AuthorizationGrantType
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm
import org.springframework.security.oauth2.jwt.JwtException
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

/**
 * De sleutelbron van de logout-token-validatie (#551): een onbekende `kid` mag de realm niet bij elk ongeauthenticeerd verzoek
 * een JWKS-ophaling laten kosten.
 */
class JwkSetBronTest {
    private val klok = MutableClock()
    private val sleutelA = RSAKeyGenerator(2048).keyID("a").algorithm(JWSAlgorithm.RS256).generate()
    private val sleutelB = RSAKeyGenerator(2048).keyID("b").algorithm(JWSAlgorithm.RS256).generate()
    private val server = MockWebServer()

    @BeforeEach
    fun start() {
        server.start()
    }

    @AfterEach
    fun stop() {
        server.shutdown()
    }

    private fun token(
        kid: String,
        sleutel: RSAKey = sleutelA,
    ): SignedJWT =
        SignedJWT(
            JWSHeader
                .Builder(JWSAlgorithm.RS256)
                .keyID(kid)
                .type(JOSEObjectType("logout+jwt"))
                .build(),
            JWTClaimsSet.Builder().subject("x").build(),
        ).apply { sign(RSASSASigner(sleutel)) }

    private fun sleutels(vararg keys: RSAKey) = JWKSet(keys.map { it.toPublicJWK() })

    private class Teller(
        var set: () -> JWKSet,
    ) {
        val aantal = AtomicInteger()

        fun ophalen(uri: String): JWKSet {
            aantal.incrementAndGet()
            return set()
        }
    }

    private fun bron(teller: Teller) = JwkSetBron("http://realm.test/certs", klok, Duration.ofSeconds(60), Duration.ofMinutes(10), teller::ophalen)

    @Test
    fun `de eerste keer wordt de JWKS opgehaald, daarna uit de cache`() {
        val teller = Teller { sleutels(sleutelA) }
        val bron = bron(teller)

        repeat(5) {
            assertThat(
                bron
                    .apply(token("a"))
                    .collectList()
                    .block()!!
                    .map { it.keyID },
            ).containsExactly("a")
        }

        assertThat(teller.aantal.get()).isEqualTo(1)
    }

    @Test
    fun `een onbekende kid binnen de cooldown geeft geen sleutel en geen ophaalverzoek, hoe vaak ook`() {
        val teller = Teller { sleutels(sleutelA) }
        val bron = bron(teller)
        bron.apply(token("a")).collectList().block()

        repeat(200) { n -> assertThat(bron.apply(token("onbekend-$n")).collectList().block()).isEmpty() }

        assertThat(teller.aantal.get()).describedAs("alleen de eerste ophaling").isEqualTo(1)
    }

    @Test
    fun `na de cooldown mag een onbekende kid een verversing uitlokken en wordt een geroteerde sleutel gevonden`() {
        val teller = Teller { sleutels(sleutelA) }
        val bron = bron(teller)
        bron.apply(token("a")).collectList().block()
        teller.set = { sleutels(sleutelA, sleutelB) }

        assertThat(bron.apply(token("b", sleutelB)).collectList().block()).describedAs("binnen de cooldown: nog onbekend").isEmpty()
        klok.advance(Duration.ofSeconds(61))

        assertThat(
            bron
                .apply(token("b", sleutelB))
                .collectList()
                .block()!!
                .map { it.keyID },
        ).containsExactly("b")
        assertThat(teller.aantal.get()).isEqualTo(2)
        repeat(20) { bron.apply(token("nog-onbekend")).collectList().block() }
        assertThat(teller.aantal.get()).describedAs("de cooldown loopt opnieuw vanaf de verversing").isEqualTo(2)
    }

    @Test
    fun `een cache die te oud is wordt ververst, ook voor een bekende kid, zodat een ingetrokken sleutel verdwijnt`() {
        val teller = Teller { sleutels(sleutelA, sleutelB) }
        val bron = bron(teller)
        assertThat(bron.apply(token("b", sleutelB)).collectList().block()).isNotEmpty()
        teller.set = { sleutels(sleutelA) }

        klok.advance(Duration.ofMinutes(11))

        assertThat(bron.apply(token("b", sleutelB)).collectList().block()).isEmpty()
        assertThat(teller.aantal.get()).isEqualTo(2)
    }

    @Test
    fun `een mislukte ophaling wordt binnen de cooldown niet herhaald en na de cooldown opnieuw geprobeerd`() {
        var storing = true
        val teller = Teller { if (storing) error("realm onbereikbaar") else sleutels(sleutelA) }
        val bron = bron(teller)

        repeat(30) { assertThat(bron.apply(token("a")).collectList().block()).isEmpty() }
        assertThat(teller.aantal.get()).isEqualTo(1)

        storing = false
        klok.advance(Duration.ofSeconds(61))

        assertThat(
            bron
                .apply(token("a"))
                .collectList()
                .block()!!
                .map { it.keyID },
        ).containsExactly("a")
        assertThat(teller.aantal.get()).isEqualTo(2)
    }

    @Test
    fun `de JWKS-decoder van de runtime haalt voor honderd onbekende kid's de JWKS een keer op`() {
        server.dispatcher = jwksDispatcher(sleutels(sleutelA))
        val registratie = registratie()
        val decoder = JwksLogoutTokenDecoders(klok).voor(registratie)

        assertThat(decoder.decode(token("a").serialize()).block()).describedAs("een token met een bekende kid wordt geverifieerd").isNotNull()
        repeat(100) { n -> runCatching { decoder.decode(token("onbekend-$n", sleutelB).serialize()).block() } }

        assertThat(server.requestCount).isEqualTo(1)
    }

    /**
     * Keycloak zet `typ: logout+jwt` in de kop van een logout-token (OIDC Back-Channel Logout, expliciete typering). Springs standaardvalidatie
     * accepteert alleen `JWT`, waardoor elk echt logout-token als claimfout werd geweigerd (gevonden met de e2e-suite, #524).
     */
    @Test
    fun `de JWKS-decoder accepteert alleen de kop typ logout+jwt van Keycloak`() {
        server.dispatcher = jwksDispatcher(sleutels(sleutelA))
        val decoder = JwksLogoutTokenDecoders(klok).voor(registratie())

        assertThat(decoder.decode(tokenMetTyp(JOSEObjectType("logout+jwt")).serialize()).block()).describedAs("logout+jwt").isNotNull()
        assertThatThrownBy { decoder.decode(tokenMetTyp(JOSEObjectType.JWT).serialize()).block() }.describedAs("JWT").isInstanceOf(JwtException::class.java)
        assertThatThrownBy { decoder.decode(tokenMetTyp(null).serialize()).block() }.describedAs("zonder typ").isInstanceOf(JwtException::class.java)
        assertThatThrownBy { decoder.decode(tokenMetTyp(JOSEObjectType("at+jwt")).serialize()).block() }.describedAs("access token").isInstanceOf(JwtException::class.java)
    }

    private fun tokenMetTyp(typ: JOSEObjectType?): SignedJWT =
        SignedJWT(
            JWSHeader
                .Builder(JWSAlgorithm.RS256)
                .keyID("a")
                .type(typ)
                .build(),
            JWTClaimsSet.Builder().subject("x").build(),
        ).apply { sign(RSASSASigner(sleutelA)) }

    /** Het vermoeden achter [JwkSetBron]: Springs eigen `withJwkSetUri` haalt voor elke onbekende `kid` opnieuw op. Faalt dit ooit, dan is de bron overbodig. */
    @Test
    fun `Springs eigen withJwkSetUri-decoder haalt voor onbekende kid's wel steeds opnieuw op`() {
        server.dispatcher = jwksDispatcher(sleutels(sleutelA))
        val decoder = NimbusReactiveJwtDecoder.withJwkSetUri(server.url("/certs").toString()).jwsAlgorithm(SignatureAlgorithm.RS256).build()

        repeat(10) { n -> runCatching { decoder.decode(token("onbekend-$n", sleutelB).serialize()).block() } }

        assertThat(server.requestCount).describedAs("een ophaling per onbekende kid").isGreaterThan(5)
    }

    private fun jwksDispatcher(set: JWKSet) =
        object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest) = MockResponse().setHeader("Content-Type", "application/json").setBody(set.toString())
        }

    private fun registratie(): ClientRegistration =
        ClientRegistration
            .withRegistrationId("bosrand")
            .clientId("portaal")
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
            .authorizationUri("http://realm.test/auth")
            .tokenUri("http://realm.test/token")
            .jwkSetUri(server.url("/certs").toString())
            .build()
}