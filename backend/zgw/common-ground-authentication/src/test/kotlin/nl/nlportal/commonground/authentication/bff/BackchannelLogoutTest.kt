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
import com.nimbusds.jose.crypto.MACSigner
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant
import java.util.Date
import java.util.UUID
import java.util.stream.Stream

/**
 * Back-channel logout (T24, #523) over HTTP: een door de IdP gestuurd logout-token beëindigt de portaalsessie, en alles wat niet
 * volledig klopt (handtekening, `iss`, `aud`, `events`, `nonce`, `exp`, `iat`, `jti`-replay, tenant) beëindigt niets en is een 400 met
 * een securityevent. Het werkt over replica's heen: zie `RedisSessieIT`.
 */
class BackchannelLogoutTest : BffTestBasis() {
    @org.springframework.beans.factory.annotation.Autowired
    private lateinit var register: OidcSessieRegister

    private val bosrand = BffTestOmgeving.bosrand
    private val wijdeveld = BffTestOmgeving.wijdeveld

    /** Wat een logout-token draagt; elke test verandert er één ding aan. */
    data class Claims(
        val issuer: String,
        val audience: List<String>,
        val sid: String? = "sid-1",
        val subject: String? = "gebruiker-1",
        val jti: String? = UUID.randomUUID().toString(),
        val uitgegeven: Instant? = Instant.now(),
        val verloopt: Instant? = Instant.now().plusSeconds(120),
        val events: Any? = mapOf(BffNamen.LOGOUT_EVENT to emptyMap<String, Any>()),
        val nonce: String? = null,
    )

    private fun claims(
        tenant: TestTenant,
        sid: String? = "sid-1",
    ) = Claims(tenant.issuer, listOf(tenant.clientId), sid = sid)

    private fun token(
        c: Claims,
        sleutel: com.nimbusds.jose.jwk.RSAKey = BffTestOmgeving.logoutSleutel,
        typ: String? = LOGOUT_TOKEN_TYP,
    ): String {
        val set =
            JWTClaimsSet
                .Builder()
                .issuer(c.issuer)
                .audience(c.audience)
                .apply {
                    c.sid?.let { claim("sid", it) }
                    c.subject?.let { subject(it) }
                    c.jti?.let { jwtID(it) }
                    c.uitgegeven?.let { issueTime(Date.from(it)) }
                    c.verloopt?.let { expirationTime(Date.from(it)) }
                    c.events?.let { claim("events", it) }
                    c.nonce?.let { claim("nonce", it) }
                }.build()
        val kop =
            JWSHeader
                .Builder(JWSAlgorithm.RS256)
                .keyID(sleutel.keyID)
                .apply { typ?.let { type(JOSEObjectType(it)) } }
                .build()
        return SignedJWT(kop, set).apply { sign(RSASSASigner(sleutel)) }.serialize()
    }

    private fun stuur(
        tenant: TestTenant,
        logoutToken: String?,
        host: String? = null,
    ) = verstuur(
        Browser(tenant, hostOverride = host),
        "POST",
        BffNamen.BACKCHANNEL_LOGOUT,
        body = logoutToken?.let { "logout_token=" + URLEncoder.encode(it, Charsets.UTF_8) } ?: "",
        inhoudstype = "application/x-www-form-urlencoded",
    )

    private fun werkt(browser: Browser) = get(browser, "/api/test/wie").status.value() == 200

    private fun inlog(
        tenant: TestTenant,
        sid: String,
    ): Browser {
        val browser = Browser(tenant)
        slaagt(log(tenant, TokenSpec(sid = sid), browser = browser))
        assertThat(werkt(browser)).describedAs("ingelogd").isTrue()
        BffTestOmgeving.gebeurtenissen.clear()
        return browser
    }

    @Test
    fun `een geldig logout-token beeindigt de portaalsessie van de sid, zonder cookie, CSRF-token of Origin`() {
        val browser = inlog(bosrand, "sid-geldig")

        val resultaat = stuur(bosrand, token(claims(bosrand, "sid-geldig")))

        assertThat(resultaat.status.value()).isEqualTo(200)
        assertThat(resultaat.responseHeaders.cacheControl).contains("no-store")
        assertThat(werkt(browser)).describedAs("de sessie is beëindigd").isFalse()
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.type to it.uitkomst }).contains(GebeurtenisType.BACKCHANNEL_LOGOUT to "geslaagd")
    }

    @Test
    fun `alleen de sessies van de sid worden beeindigd, ook bij dezelfde sid bij een andere tenant`() {
        val dezelfde = inlog(bosrand, "sid-gedeeld")
        val anderSid = inlog(bosrand, "sid-ander")
        val anderTenant = inlog(wijdeveld, "sid-gedeeld")

        assertThat(stuur(bosrand, token(claims(bosrand, "sid-gedeeld"))).status.value()).isEqualTo(200)

        assertThat(werkt(dezelfde)).isFalse()
        assertThat(werkt(anderSid)).describedAs("een andere sid van dezelfde tenant").isTrue()
        assertThat(werkt(anderTenant)).describedAs("dezelfde sid bij een andere tenant").isTrue()
    }

    @Test
    fun `een logout-token voor een sid zonder sessie is geen fout`() {
        assertThat(stuur(bosrand, token(claims(bosrand, "sid-onbekend"))).status.value()).isEqualTo(200)
    }

    @Test
    fun `een herhaald logout-token (jti-replay) wordt geweigerd`() {
        val browser = inlog(bosrand, "sid-replay")
        val geldig = token(claims(bosrand, "sid-replay"))

        assertThat(stuur(bosrand, geldig).status.value()).isEqualTo(200)
        assertThat(werkt(browser)).isFalse()
        BffTestOmgeving.gebeurtenissen.clear()

        // dezelfde jti nog eens, nu met een sessie van een andere IdP-sessie ernaast: niets mag nog gebeuren
        val nieuw = inlog(bosrand, "sid-replay-nieuw")
        assertThat(stuur(bosrand, geldig).status.value()).isEqualTo(400)
        assertThat(werkt(nieuw)).describedAs("een replay beëindigt niets").isTrue()
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.type to it.reden }).containsExactly(GebeurtenisType.LOGOUT_TOKEN_GEWEIGERD to Reden.LOGOUT_TOKEN_REPLAY)
    }

    @Test
    fun `een logout-token van een andere tenant wordt geweigerd en raakt niets`() {
        val browser = inlog(bosrand, "sid-tenant")

        // een geldig token van Het Wijde Veld op de host van De Bosrand, en andersom
        assertThat(stuur(bosrand, token(claims(wijdeveld, "sid-tenant"))).status.value()).isEqualTo(400)
        assertThat(stuur(wijdeveld, token(claims(bosrand, "sid-tenant"))).status.value()).isEqualTo(400)

        assertThat(werkt(browser)).isTrue()
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.type to it.reden }).containsExactly(
            GebeurtenisType.LOGOUT_TOKEN_GEWEIGERD to Reden.TENANT,
            GebeurtenisType.LOGOUT_TOKEN_GEWEIGERD to Reden.TENANT,
        )
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.oin }).containsExactly(bosrand.oin.value, wijdeveld.oin.value)
    }

    @Test
    fun `een logout-token met een andere handtekening of een ander algoritme wordt geweigerd`() {
        val browser = inlog(bosrand, "sid-sleutel")
        val vreemd = RSAKeyGenerator(2048).keyID(BffTestOmgeving.logoutSleutel.keyID).algorithm(JWSAlgorithm.RS256).generate()
        val geknoeid = token(claims(bosrand, "sid-sleutel")).split(".").let { "${it[0]}.${it[1]}.${it[2].reversed()}" }
        val hmac =
            SignedJWT(
                JWSHeader
                    .Builder(JWSAlgorithm.HS256)
                    .keyID(BffTestOmgeving.logoutSleutel.keyID)
                    .type(JOSEObjectType("logout+jwt"))
                    .build(),
                JWTClaimsSet
                    .Builder()
                    .issuer(bosrand.issuer)
                    .audience(bosrand.clientId)
                    .jwtID("x")
                    .issueTime(Date())
                    .claim("sid", "sid-sleutel")
                    .claim("events", mapOf(BffNamen.LOGOUT_EVENT to emptyMap<String, Any>()))
                    .build(),
            ).apply { sign(MACSigner(ByteArray(32) { 1 })) }.serialize()
        val zonderHandtekening = token(claims(bosrand, "sid-sleutel")).split(".").let { "${it[0]}.${it[1]}." }

        listOf(token(claims(bosrand, "sid-sleutel"), vreemd), geknoeid, hmac, zonderHandtekening).forEach {
            assertThat(stuur(bosrand, it).status.value()).isEqualTo(400)
        }

        assertThat(werkt(browser)).isTrue()
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.reden }).allMatch { it == Reden.LOGOUT_TOKEN_HANDTEKENING || it == Reden.LOGOUT_TOKEN_CLAIMS }
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.type }).containsOnly(GebeurtenisType.LOGOUT_TOKEN_GEWEIGERD)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("onjuisteClaims")
    fun `een logout-token met onjuiste claims wordt geweigerd en raakt niets`(
        naam: String,
        wijzig: (Claims) -> Claims,
    ) {
        val browser = inlog(bosrand, "sid-claims")

        val resultaat = stuur(bosrand, token(wijzig(claims(bosrand, "sid-claims"))))

        assertThat(resultaat.status.value()).describedAs(naam).isEqualTo(400)
        assertThat(werkt(browser)).describedAs(naam).isTrue()
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.type to it.reden }).describedAs(naam).containsExactly(GebeurtenisType.LOGOUT_TOKEN_GEWEIGERD to Reden.LOGOUT_TOKEN_CLAIMS)
        assertThat(beveiligingsregels.filter { "logout_token_geweigerd" in it }.single()).doesNotContain("sid-claims")
    }

    @Test
    fun `een login die zich na de logout registreert op de beeindigde sid overleeft niet (race tussen login en logout)`() {
        assertThat(stuur(bosrand, token(claims(bosrand, "sid-race"))).status.value()).describedAs("de logout komt eerst, er is nog geen sessie").isEqualTo(200)
        BffTestOmgeving.gebeurtenissen.clear()

        val browser = Browser(bosrand)
        log(bosrand, TokenSpec(sid = "sid-race"), browser = browser)

        assertThat(werkt(browser)).describedAs("de sessie van een al beëindigde IdP-sessie is niet bruikbaar").isFalse()
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.type to it.reden }).contains(GebeurtenisType.BACKCHANNEL_LOGOUT to Reden.BACKCHANNEL)
    }

    @Test
    fun `een sessie die de logout miste (verwijdering mislukt) eindigt bij het eerstvolgende request door de tombstone`() {
        val browser = inlog(bosrand, "sid-gemist")
        register.markeerBeeindigd(bosrand.oin.value, "sid-gemist", Duration.ofHours(1)).block()

        assertThat(werkt(browser)).isFalse()
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.type to it.reden }).containsExactly(GebeurtenisType.BACKCHANNEL_LOGOUT to Reden.BACKCHANNEL)
    }

    @Test
    fun `de tombstone van een sid geldt alleen bij de eigen tenant`() {
        val anderTenant = inlog(wijdeveld, "sid-tombstone")

        assertThat(stuur(bosrand, token(claims(bosrand, "sid-tombstone"))).status.value()).isEqualTo(200)

        assertThat(werkt(anderTenant)).isTrue()
    }

    @Test
    fun `een logout-token met een kapotte payload geeft 400 en een securityevent, geen 500`() {
        val enc =
            java.util.Base64
                .getUrlEncoder()
                .withoutPadding()
        val kop = enc.encodeToString("{\"alg\":\"RS256\",\"kid\":\"logout-test\"}".toByteArray())
        val kapot = "$kop.${enc.encodeToString("dit is geen json".toByteArray())}.${enc.encodeToString("x".toByteArray())}"
        val geenObject = "$kop.${enc.encodeToString("[1,2]".toByteArray())}.${enc.encodeToString("x".toByteArray())}"

        listOf(kapot, geenObject, "a.b", "geen-jwt").forEach {
            assertThat(stuur(bosrand, it).status.value()).describedAs(it).isEqualTo(400)
        }

        assertThat(BffTestOmgeving.gebeurtenissen.map { it.type to it.reden }).containsOnly(GebeurtenisType.LOGOUT_TOKEN_GEWEIGERD to Reden.LOGOUT_TOKEN_CLAIMS)
        assertThat(BffTestOmgeving.gebeurtenissen).hasSize(4)
    }

    @Test
    fun `een formulier zonder, met twee of met een te groot logout-token wordt geweigerd`() {
        val geldig = token(claims(bosrand, "sid-formulier"))

        assertThat(stuur(bosrand, null).status.value()).isEqualTo(400)
        assertThat(stuur(bosrand, "a".repeat(9000)).status.value()).isEqualTo(400)
        val dubbel =
            verstuur(
                Browser(bosrand),
                "POST",
                BffNamen.BACKCHANNEL_LOGOUT,
                body = "logout_token=${URLEncoder.encode(geldig, Charsets.UTF_8)}&logout_token=${URLEncoder.encode(geldig, Charsets.UTF_8)}",
                inhoudstype = "application/x-www-form-urlencoded",
            )
        assertThat(dubbel.status.value()).isEqualTo(400)
        val json = verstuur(Browser(bosrand), "POST", BffNamen.BACKCHANNEL_LOGOUT, body = "{\"logout_token\":\"$geldig\"}", inhoudstype = "application/json")
        assertThat(json.status.value()).isEqualTo(400)
    }

    @Test
    fun `de logout-URI hoort bij de host van de tenant en is alleen een POST`() {
        val onbekend = verstuur(Browser(bosrand, hostOverride = "onbekend.test"), "POST", BffNamen.BACKCHANNEL_LOGOUT, body = "logout_token=x", inhoudstype = "application/x-www-form-urlencoded")
        assertThat(onbekend.status.value()).isEqualTo(404)
        assertThat(get(Browser(bosrand), BffNamen.BACKCHANNEL_LOGOUT).status.value()).isEqualTo(405)
    }

    @Test
    fun `een logout-token zonder exp maar met een verse iat is geldig, een oude iat niet`() {
        inlog(bosrand, "sid-exp")

        assertThat(stuur(bosrand, token(claims(bosrand, "sid-exp").copy(verloopt = null))).status.value()).isEqualTo(200)
        assertThat(stuur(bosrand, token(claims(bosrand, "sid-exp").copy(verloopt = null, uitgegeven = Instant.now().minus(Duration.ofMinutes(10))))).status.value()).isEqualTo(400)
    }

    @Test
    fun `alleen een logout-token met typ logout+jwt wordt geaccepteerd`() {
        inlog(bosrand, "sid-typ")

        listOf("JWT", "at+jwt", null).forEach { typ ->
            assertThat(stuur(bosrand, token(claims(bosrand, "sid-typ"), typ = typ)).status.value()).describedAs("typ: $typ").isEqualTo(400)
        }
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.type }).containsOnly(GebeurtenisType.LOGOUT_TOKEN_GEWEIGERD)
        assertThat(stuur(bosrand, token(claims(bosrand, "sid-typ"))).status.value()).isEqualTo(200)
    }

    @Test
    fun `een logout-token van een minuut oud is geldig, een van drie minuten oud niet`() {
        inlog(bosrand, "sid-leeftijd")
        val drieMinuten = claims(bosrand, "sid-leeftijd").copy(uitgegeven = Instant.now().minus(Duration.ofMinutes(3)), verloopt = null)
        val eenMinuut = claims(bosrand, "sid-leeftijd").copy(uitgegeven = Instant.now().minus(Duration.ofMinutes(1)), verloopt = null)

        assertThat(stuur(bosrand, token(drieMinuten)).status.value()).isEqualTo(400)
        assertThat(stuur(bosrand, token(eenMinuut)).status.value()).isEqualTo(200)
    }

    companion object {
        private const val LOGOUT_TOKEN_TYP = "logout+jwt"

        @JvmStatic
        fun onjuisteClaims(): Stream<Arguments> =
            Stream.of(
                geval("aud van een andere client") { it.copy(audience = listOf("andere-client")) },
                geval("aud ontbreekt") { it.copy(audience = emptyList()) },
                geval("events ontbreekt") { it.copy(events = null) },
                geval("events zonder de logout-gebeurtenis") { it.copy(events = mapOf("http://schemas.openid.net/event/andere" to emptyMap<String, Any>())) },
                geval("events is geen object") { it.copy(events = "backchannel-logout") },
                geval("nonce aanwezig (een ID-token)") { it.copy(nonce = "abc") },
                geval("jti ontbreekt") { it.copy(jti = null) },
                geval("jti leeg") { it.copy(jti = " ") },
                geval("sid ontbreekt") { it.copy(sid = null) },
                geval("iat ontbreekt") { it.copy(uitgegeven = null) },
                geval("iat te oud") { it.copy(uitgegeven = Instant.now().minus(Duration.ofMinutes(10)), verloopt = Instant.now().plusSeconds(60)) },
                geval("iat in de toekomst") { it.copy(uitgegeven = Instant.now().plus(Duration.ofMinutes(10)), verloopt = Instant.now().plus(Duration.ofMinutes(12))) },
                geval("exp verstreken") { it.copy(uitgegeven = Instant.now().minusSeconds(200), verloopt = Instant.now().minusSeconds(120)) },
            )

        private fun geval(
            naam: String,
            wijzig: (Claims) -> Claims,
        ) = Arguments.of(naam, wijzig)
    }
}