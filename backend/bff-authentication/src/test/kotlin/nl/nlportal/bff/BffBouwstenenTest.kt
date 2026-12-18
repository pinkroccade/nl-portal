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
package nl.nlportal.bff

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import nl.nlportal.core.tenancy.Authenticatie
import nl.nlportal.core.tenancy.Betrouwbaarheidsniveau
import nl.nlportal.core.tenancy.Inlogmiddel
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.tenancy.Omgevingstype
import nl.nlportal.core.tenancy.Sessie
import nl.nlportal.core.tenancy.TenantDefinition
import nl.nlportal.core.tenancy.Thema
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import org.slf4j.LoggerFactory
import org.springframework.security.oauth2.core.oidc.OidcIdToken
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import java.util.stream.Stream

class InlogbeslisserTest {
    private val nu = Instant.parse("2026-11-21T12:00:00Z")
    private val beslisser = Inlogbeslisser()

    private fun tenant(
        middelen: Set<Inlogmiddel> = setOf(Inlogmiddel.DIGID, Inlogmiddel.YIVI, Inlogmiddel.EHERKENNING, Inlogmiddel.GEBRUIKERSNAAM),
        minimum: Betrouwbaarheidsniveau = Betrouwbaarheidsniveau.BASIS,
    ) = TenantDefinition(
        Oin("00000099000000000001"),
        "T",
        Omgevingstype.ONTWIKKELING,
        listOf("t.test"),
        Thema(titel = "t"),
        middelen,
        Authenticatie("https://login.example/realms/t", "/k.jwk"),
        minimum,
        Sessie(),
    )

    private fun token(
        wijzig: MutableMap<String, Any>.() -> Unit = {},
    ): OidcIdToken {
        val claims =
            mutableMapOf<String, Any>(
                "iss" to "https://login.example/realms/t",
                "sub" to "s",
                "aud" to listOf("nl-portal-backend"),
                "iat" to nu,
                "exp" to nu.plusSeconds(60),
                "auth_time" to nu,
                "inlogmiddel" to "digid",
                "acr" to "substantieel",
            )
        claims.wijzig()
        return OidcIdToken("t", nu, nu.plusSeconds(60), claims)
    }

    private fun userInfo(
        bsn: String? = "s00000000:999993653",
        legal: String? = null,
        ninType: Any? = "BSN",
    ): Map<String, Any> =
        buildMap {
            bsn?.let { put("nin", it) }
            ninType?.let { put("nin_type", it) }
            legal?.let { put("legal_subject_id", it) }
        }

    private fun reden(
        t: OidcIdToken,
        tenant: TenantDefinition = tenant(),
        start: Instant? = nu,
        userInfo: Map<String, Any> = userInfo(),
    ) = (beslisser.beslis(tenant, t, userInfo, start) as? Inlogbeslissing.Geweigerd)?.reden

    @Test
    fun `een geldig DigiD-token geeft een burger met inlogmiddel en niveau`() {
        val beslissing = beslisser.beslis(tenant(), token(), userInfo(), nu) as Inlogbeslissing.Toegestaan

        assertThat(beslissing.identiteit.vertegenwoordigde.identificatie).isEqualTo("999993653")
        assertThat(beslissing.identiteit.gebruiker.inlogmiddel).isEqualTo(Inlogmiddel.DIGID)
        assertThat(beslissing.identiteit.gebruiker.niveau).isEqualTo(Betrouwbaarheidsniveau.SUBSTANTIEEL)
    }

    @Test
    fun `het BSN komt uit de userinfo en een BSN in het ID-token weigert de login`() {
        val metBsnInIdToken = token { put("nin", "s00000000:999993653") }

        assertThat(reden(metBsnInIdToken, userInfo = userInfo(null))).isEqualTo(Reden.BSN_IN_ID_TOKEN)
        assertThat(reden(metBsnInIdToken, userInfo = userInfo())).isEqualTo(Reden.BSN_IN_ID_TOKEN)
        assertThat(reden(token(), userInfo = userInfo(null))).isEqualTo(Reden.BSN_ONGELDIG)
    }

    @Test
    fun `een DigiD-BSN dat niet als BSN is gekwalificeerd weigert de login`() {
        assertThat(reden(token(), userInfo = userInfo(ninType = null))).isEqualTo(Reden.NIN_TYPE)
        assertThat(reden(token(), userInfo = userInfo(ninType = "SSN"))).isEqualTo(Reden.NIN_TYPE)
        assertThat(reden(token(), userInfo = userInfo(ninType = "bsn"))).isEqualTo(Reden.NIN_TYPE)
        assertThat(reden(token(), userInfo = userInfo(ninType = 7))).isEqualTo(Reden.NIN_TYPE)
        assertThat(reden(token(), userInfo = userInfo(ninType = listOf("BSN")))).isEqualTo(Reden.NIN_TYPE)
    }

    @Test
    fun `elk ondersteund inlogmiddel moet nin, nin_type en acr leveren`() {
        Inlogbeslisser.VERPLICHT.forEach { (middel, claims) ->
            assertThat(claims).containsExactlyInAnyOrder("nin", "nin_type", "acr")
            assertThat(middel).isIn(Inlogmiddel.DIGID, Inlogmiddel.YIVI, Inlogmiddel.GEBRUIKERSNAAM)
        }
        assertThat(Inlogbeslisser.VERPLICHT.keys).containsExactlyInAnyOrder(Inlogmiddel.DIGID, Inlogmiddel.YIVI, Inlogmiddel.GEBRUIKERSNAAM)
    }

    @Test
    fun `yivi en gebruikersnaam hebben nin_type net zo nodig als DigiD`() {
        assertThat(reden(yiviToken(), userInfo = userInfo("999993653", ninType = null))).isEqualTo(Reden.NIN_TYPE)
        assertThat(
            reden(
                token {
                    put("inlogmiddel", "gebruikersnaam")
                    put("acr", "basis")
                },
                userInfo = userInfo("999993653", ninType = null),
            ),
        ).isEqualTo(Reden.NIN_TYPE)
        assertThat(
            reden(
                token {
                    put("inlogmiddel", "gebruikersnaam")
                    put("acr", "basis")
                },
                userInfo = userInfo("999993653"),
            ),
        ).isNull()
    }

    @Test
    fun `een nin zonder sectorcode, of met de sectorcode van het type, geeft hetzelfde BSN`() {
        listOf("999993653", "s00000000:999993653").forEach { nin ->
            val beslissing = beslisser.beslis(tenant(), token(), userInfo(nin), nu) as Inlogbeslissing.Toegestaan
            assertThat(beslissing.identiteit.vertegenwoordigde.identificatie).isEqualTo("999993653")
        }
    }

    @Test
    fun `een afwijkende sectorcode, een lege of dubbele prefix of een foutieve elfproef weigert`() {
        listOf("s00000001:999993653", "S00000000:999993653", "s00000000:", ":999993653", "s00000000:s00000000:999993653", "s00000000:123456789", " 999993653")
            .forEach { nin -> assertThat(reden(token(), userInfo = userInfo(nin))).describedAs(nin).isEqualTo(Reden.BSN_ONGELDIG) }
    }

    @Test
    fun `een ontbrekend of onbekend nin_type weigert, ook bij een geldig nin`() {
        listOf(null, "", "SSN", "bsn", "PSEUDONIEM", 7).forEach { type ->
            assertThat(reden(token(), userInfo = userInfo("999993653", ninType = type))).describedAs("$type").isEqualTo(Reden.NIN_TYPE)
        }
    }

    @Test
    fun `een nin die geen tekst is weigert`() {
        assertThat(reden(token(), userInfo = mapOf("nin" to 999993653, "nin_type" to "BSN"))).isEqualTo(Reden.BSN_ONGELDIG)
    }

    @Test
    fun `legal_subject in de userinfo weigert net als legal_subject_id`() {
        assertThat(reden(token(), userInfo = userInfo() + ("legal_subject" to "s00000000:999993847"))).isEqualTo(Reden.VERTEGENWOORDIGING)
        assertThat(reden(token(), userInfo = userInfo() + ("legal_subject" to ""))).isNull()
        assertThat(reden(token { put("legal_subject", "s00000000:999993847") })).isEqualTo(Reden.BSN_IN_ID_TOKEN)
    }

    @Test
    fun `een vertegenwoordigde in de userinfo weigert de login en in het ID-token geldt dat als BSN in het ID-token`() {
        assertThat(reden(token(), userInfo = userInfo(legal = "s00000000:999993847"))).isEqualTo(Reden.VERTEGENWOORDIGING)
        assertThat(reden(token(), userInfo = userInfo(legal = ""))).isNull()
        assertThat(reden(token(), userInfo = userInfo(legal = "  "))).isNull()
        assertThat(reden(token { put("legal_subject_id", "s00000000:999993847") })).isEqualTo(Reden.BSN_IN_ID_TOKEN)
        assertThat(reden(token { put("legal_subject_id", "") })).isEqualTo(Reden.BSN_IN_ID_TOKEN)
    }

    @Test
    fun `eHerkenning en DigiD machtigen worden geweigerd ook als de tenant ze aan heeft staan`() {
        assertThat(reden(token { put("inlogmiddel", "eherkenning") })).isEqualTo(Reden.INLOGMIDDEL_NIET_ONDERSTEUND)
        assertThat(reden(token { put("inlogmiddel", "digid-machtigen") }, tenant(setOf(Inlogmiddel.DIGID_MACHTIGEN)))).isEqualTo(Reden.INLOGMIDDEL_NIET_ONDERSTEUND)
    }

    /** Yivi komt via een broker (#677): het contract is hetzelfde als bij DigiD; het niveau staat vast op basis tot #529. */
    private fun yiviToken(wijzig: MutableMap<String, Any>.() -> Unit = {}) =
        token {
            put("inlogmiddel", "yivi")
            put("acr", "basis")
            wijzig()
        }

    @Test
    fun `een Yivi-token geeft een burger met het BSN en niveau Basis`() {
        val beslissing = beslisser.beslis(tenant(), yiviToken(), userInfo("999993653"), nu) as Inlogbeslissing.Toegestaan

        assertThat(beslissing.identiteit.vertegenwoordigde.identificatie).isEqualTo("999993653")
        assertThat(beslissing.identiteit.gebruiker.inlogmiddel).isEqualTo(Inlogmiddel.YIVI)
        assertThat(beslissing.identiteit.gebruiker.niveau).isEqualTo(Betrouwbaarheidsniveau.BASIS)
    }

    @Test
    fun `een Yivi-BSN met een ongeldig nummer of zonder BSN wordt geweigerd`() {
        assertThat(reden(yiviToken(), userInfo = userInfo("s00000001:999993653"))).isEqualTo(Reden.BSN_ONGELDIG)
        assertThat(reden(yiviToken(), userInfo = userInfo("123456789"))).isEqualTo(Reden.BSN_ONGELDIG)
        assertThat(reden(yiviToken(), userInfo = userInfo(null))).isEqualTo(Reden.BSN_ONGELDIG)
    }

    @Test
    fun `een Yivi-token met een onbekende of ontbrekende acr wordt geweigerd`() {
        assertThat(reden(yiviToken { put("acr", "http://eidas.europa.eu/LoA/low") }, userInfo = userInfo("999993653"))).isEqualTo(Reden.NIVEAU_ONBEKEND)
        assertThat(reden(yiviToken { remove("acr") }, userInfo = userInfo("999993653"))).isEqualTo(Reden.NIVEAU_ONTBREEKT)
    }

    @Test
    fun `een tenant met minimumniveau substantieel weigert Yivi op het vaste niveau laag`() {
        assertThat(reden(yiviToken(), tenant(minimum = Betrouwbaarheidsniveau.SUBSTANTIEEL), userInfo = userInfo("999993653"))).isEqualTo(Reden.NIVEAU_TE_LAAG)
    }

    @Test
    fun `Yivi met een BSN in het ID-token wordt geweigerd`() {
        assertThat(reden(yiviToken { put("nin", "999993653") }, userInfo = userInfo("999993653"))).isEqualTo(Reden.BSN_IN_ID_TOKEN)
    }

    @Test
    fun `de acr is al genormaliseerd door Keycloak, dus alleen de vier niveaunamen gelden, elke andere waarde is onbekend`() {
        Betrouwbaarheidsniveau.entries.forEach { niveau ->
            val beslissing = beslisser.beslis(tenant(minimum = Betrouwbaarheidsniveau.BASIS), token { put("acr", niveau.waarde) }, userInfo(), nu) as Inlogbeslissing.Toegestaan
            assertThat(beslissing.identiteit.gebruiker.niveau).isEqualTo(niveau)
        }
        listOf("Basis", "BASIS", " basis", "urn:oasis:names:tc:SAML:2.0:ac:classes:Smartcard", "http://eidas.europa.eu/LoA/high", "0", "laag").forEach { acr ->
            assertThat(reden(token { put("acr", acr) })).describedAs(acr).isEqualTo(Reden.NIVEAU_ONBEKEND)
        }
        assertThat(reden(token { put("acr", 3) })).isEqualTo(Reden.NIVEAU_ONBEKEND)
        assertThat(reden(token { put("acr", "") })).isEqualTo(Reden.NIVEAU_ONTBREEKT)
        assertThat(reden(token { remove("acr") })).isEqualTo(Reden.NIVEAU_ONTBREEKT)
    }

    /** Rang (1 = basis ... 4 = hoog) tegen het minimum van de tenant (1 ... 4): toegestaan als de rang het minimum haalt. */
    @ParameterizedTest(name = "{0} bij minimum {1}")
    @MethodSource("niveauMatrix")
    fun `een niveau wordt toegelaten als het minstens het minimum van de tenant is`(
        rang: Int,
        minimum: Int,
    ) {
        val niveaus = Betrouwbaarheidsniveau.entries

        val uitslag = reden(token { put("acr", niveaus[rang - 1].waarde) }, tenant(minimum = niveaus[minimum - 1]))

        assertThat(uitslag).isEqualTo(if (rang >= minimum) null else Reden.NIVEAU_TE_LAAG)
    }

    @Test
    fun `auth_time mag hooguit de marge voor het begin van de login liggen`() {
        assertThat(reden(token { put("auth_time", nu.minus(Inlogbeslisser.AUTH_TIME_MARGE)) })).isNull()
        assertThat(reden(token { put("auth_time", nu.minus(Inlogbeslisser.AUTH_TIME_MARGE).minusSeconds(1)) })).isEqualTo(Reden.AUTH_TIME)
        assertThat(reden(token(), start = null)).isEqualTo(Reden.AUTH_TIME)
    }

    @Test
    fun `een andere issuer of client wordt geweigerd`() {
        assertThat(reden(token { put("iss", "https://login.example/realms/andere") })).isEqualTo(Reden.ISSUER)
        assertThat(reden(token { put("aud", listOf("andere-client")) })).isEqualTo(Reden.CLIENT)
        assertThat(reden(token { put("azp", "andere-client") })).isEqualTo(Reden.CLIENT)
        assertThat(reden(token { put("sub", " ") })).isEqualTo(Reden.SUBJECT)
    }

    @ParameterizedTest
    @CsvSource("999993653,true", "999993847,true", "123456782,true", "123456789,false", "000000000,false", "99999365,false", "9999936534,false", "99999365a,false", "'',false")
    fun `een BSN heeft negen cijfers met een geldige elfproef`(
        nummer: String,
        geldig: Boolean,
    ) {
        assertThat(NinNormalisatie.geldigBsn(nummer)).isEqualTo(geldig)
    }

    @Test
    fun `de Betrouwbaarheidsniveaus zijn geordend zoals de tabel`() {
        assertThat(Betrouwbaarheidsniveau.entries).containsExactly(
            Betrouwbaarheidsniveau.BASIS,
            Betrouwbaarheidsniveau.MIDDEN,
            Betrouwbaarheidsniveau.SUBSTANTIEEL,
            Betrouwbaarheidsniveau.HOOG,
        )
        assertThat(Betrouwbaarheidsniveau.BASIS < Betrouwbaarheidsniveau.MIDDEN).isTrue()
        assertThat(Betrouwbaarheidsniveau.SUBSTANTIEEL < Betrouwbaarheidsniveau.HOOG).isTrue()
    }

    companion object {
        @JvmStatic
        fun niveauMatrix(): Stream<Arguments> = (1..4).flatMap { rang -> (1..4).map { minimum -> Arguments.of(rang, minimum) } }.stream()
    }
}

class ClientSleutelsTest {
    @TempDir
    lateinit var dir: Path

    private fun sleutel(
        kid: String? = "k1",
        alg: JWSAlgorithm? = JWSAlgorithm.PS256,
        bits: Int = 3072,
    ): RSAKey =
        RSAKeyGenerator(bits)
            .also { g ->
                kid?.let { g.keyID(it) }
                alg?.let { g.algorithm(it) }
            }.generate()

    private fun tenant(
        oin: String,
        bestand: String,
    ) = TenantDefinition(
        Oin(oin),
        "T",
        Omgevingstype.ONTWIKKELING,
        listOf("$oin.test"),
        Thema(titel = "t"),
        setOf(Inlogmiddel.GEBRUIKERSNAAM),
        Authenticatie("https://login.example/realms/$oin", bestand),
        Betrouwbaarheidsniveau.BASIS,
        Sessie(),
    )

    private fun schrijf(
        naam: String,
        inhoud: String,
    ): String =
        dir
            .resolve(naam)
            .also {
                Files.createDirectories(it.parent)
                Files.writeString(it, inhoud)
            }.toString()

    private val a = "00000099000000000001"
    private val b = "00000099000000000002"

    @Test
    fun `een geldige sleutel per tenant laadt, een relatief pad is relatief aan de sleutelmap`() {
        schrijf("$a/a.jwk", sleutel("ka").toJSONString())
        schrijf("$b/b.jwk", sleutel("kb").toJSONString())

        val sleutels = TenantClientSleutels.laad(listOf(tenant(a, "$a/a.jwk"), tenant(b, dir.resolve(b).resolve("b.jwk").toString())), dir)

        assertThat(sleutels.voor(Oin(a)).keyID).isEqualTo("ka")
        assertThat(sleutels.voor(Oin(b)).keyID).isEqualTo("kb")
        assertThatThrownBy { sleutels.voor(Oin("00000099000000000009")) }.hasMessageContaining("Geen clientsleutel")
    }

    private fun weigert(
        inhoud: String?,
        bevat: String,
    ) {
        val bestand = if (inhoud == null) "$a/bestaat-niet.jwk" else schrijf("$a/x.jwk", inhoud).let { "$a/x.jwk" }
        assertThatThrownBy { TenantClientSleutels.laad(listOf(tenant(a, bestand)), dir) }
            .hasMessageContaining(bevat)
            .hasMessageContaining("Tenant $a")
            .hasMessageNotContaining(dir.toString())
            .hasMessageNotContaining("x.jwk")
    }

    @Test
    fun `een onbruikbare sleutel laat de runtime niet starten en toont geen sleuteldelen`() {
        weigert(null, "ontbreekt")
        weigert("geen json", "geen geldige JWK")
        weigert(sleutel().toPublicJWK().toJSONString(), "niet privé")
        weigert(sleutel(kid = null).toJSONString(), "kid")
        weigert(sleutel(alg = null).toJSONString(), "PS256")
        weigert(sleutel(alg = JWSAlgorithm.RS256).toJSONString(), "PS256")
        weigert(sleutel(bits = 2048).toJSONString(), "3072")
        weigert(
            com.nimbusds.jose.jwk.gen
                .ECKeyGenerator(com.nimbusds.jose.jwk.Curve.P_256)
                .keyID("e")
                .generate()
                .toJSONString(),
            "geen RSA",
        )
    }

    @Test
    fun `twee tenants met dezelfde keyId of dezelfde sleutel laten de runtime niet starten`() {
        val gedeeld = sleutel("zelfde")
        schrijf("$a/a.jwk", sleutel("zelfde").toJSONString())
        schrijf("$b/b.jwk", sleutel("zelfde").toJSONString())
        schrijf("$a/c.jwk", gedeeld.toJSONString())
        schrijf(
            "$b/d.jwk",
            RSAKey
                .Builder(gedeeld.toRSAPublicKey())
                .privateKey(gedeeld.toRSAPrivateKey())
                .keyID("andere-kid")
                .algorithm(JWSAlgorithm.PS256)
                .build()
                .toJSONString(),
        )

        assertThatThrownBy { TenantClientSleutels.laad(listOf(tenant(a, "$a/a.jwk"), tenant(b, "$b/b.jwk")), dir) }.hasMessageContaining("keyId")
        assertThatThrownBy { TenantClientSleutels.laad(listOf(tenant(a, "$a/c.jwk"), tenant(b, "$b/d.jwk")), dir) }.hasMessageContaining("dezelfde clientsleutel")
    }

    @Test
    fun `een sleutelbestand buiten de map van de eigen tenant laat de runtime niet starten, ook niet via een omweg of een symlink`() {
        schrijf("$b/b.jwk", sleutel("kb").toJSONString())
        schrijf("$a/a.jwk", sleutel("ka").toJSONString())

        // een pad dat via .. naar de map van een andere tenant ontsnapt, en een absoluut pad naar die map
        listOf("$a/../$b/b.jwk", "../${dir.fileName}/$b/b.jwk", dir.resolve(b).resolve("b.jwk").toString()).forEach { pad ->
            assertThatThrownBy { TenantClientSleutels.laad(listOf(tenant(a, pad)), dir) }
                .hasMessageContaining("niet in de map van deze tenant")
                .hasMessageContaining("Tenant $a")
                .hasMessageNotContaining(b.plus("/b.jwk"))
        }
        // een symlink in de eigen map naar de sleutel van een andere tenant (alleen waar het OS symlinks toestaat)
        val link = dir.resolve(a).resolve("link.jwk")
        val kanLinken = runCatching { Files.createSymbolicLink(link, dir.resolve(b).resolve("b.jwk")) }.isSuccess
        if (kanLinken) {
            assertThatThrownBy { TenantClientSleutels.laad(listOf(tenant(a, "$a/link.jwk")), dir) }.hasMessageContaining("niet in de map van deze tenant")
        }
    }

    @Test
    fun `een ontbrekende map van de tenant of een map in plaats van een bestand laat de runtime niet starten`() {
        schrijf("$a/a.jwk", sleutel("ka").toJSONString())
        Files.createDirectories(dir.resolve(a).resolve("map.jwk"))

        assertThatThrownBy { TenantClientSleutels.laad(listOf(tenant(b, "$b/b.jwk")), dir) }.hasMessageContaining("ontbreekt").hasMessageContaining("Tenant $b")
        assertThatThrownBy { TenantClientSleutels.laad(listOf(tenant(a, "$a/map.jwk")), dir) }.hasMessageContaining("geen bestand")
    }
}

class BrokerBasisTest {
    private fun valtOnder(
        issuer: String,
        broker: String,
    ) = BrokerBasis.valtOnder(URI.create(issuer), URI.create(broker))

    @Test
    fun `de issuer valt onder de basis-URL op schema, host, poort en padsegmenten`() {
        assertThat(valtOnder("https://login.example/realms/x", "https://login.example")).isTrue()
        assertThat(valtOnder("https://login.example/auth/realms/x", "https://login.example/auth/")).isTrue()
        assertThat(valtOnder("https://LOGIN.example/realms/x", "https://login.example")).isTrue()
        assertThat(valtOnder("https://login.example:443/realms/x", "https://login.example")).isTrue()
        assertThat(valtOnder("http://login.example/realms/x", "https://login.example")).isFalse()
        assertThat(valtOnder("https://login.example.evil.nl/realms/x", "https://login.example")).isFalse()
        assertThat(valtOnder("https://login.example:8443/realms/x", "https://login.example")).isFalse()
        assertThat(valtOnder("https://login.example/authx/realms/x", "https://login.example/auth")).isFalse()
        assertThat(valtOnder("https://login.example/realms/x", "https://login.example/auth")).isFalse()
    }
}

class GeheugenEenmaligeOpslagTest {
    private val klok = MutableClock()
    private val opslag = GeheugenEenmaligeOpslag(klok)

    @Test
    fun `een waarde is hooguit een keer te nemen en verloopt na de ttl`() {
        opslag.zet("k", "v", Duration.ofSeconds(10)).block()

        assertThat(opslag.lees("k").block()).isEqualTo("v")
        assertThat(opslag.neem("k").block()).isEqualTo("v")
        assertThat(opslag.neem("k").block()).isNull()

        opslag.zet("k", "v", Duration.ofSeconds(10)).block()
        klok.advance(Duration.ofSeconds(10))
        assertThat(opslag.lees("k").block()).isNull()
        opslag.zet("k2", "v", Duration.ofSeconds(10)).block()
        opslag.verwijder("k2").block()
        assertThat(opslag.lees("k2").block()).isNull()
    }
}

class LogBeveiligingsgebeurtenissenTest {
    @Test
    fun `een event is een logregel met vaste velden en zonder stuurtekens uit een iss`() {
        val logger = LoggerFactory.getLogger("nl.nlportal.beveiliging") as Logger
        val appender = ListAppender<ILoggingEvent>().also { it.start() }
        logger.addAppender(appender)
        try {
            LogBeveiligingsgebeurtenissen().registreer(
                Beveiligingsgebeurtenis(GebeurtenisType.LOGIN_GEWEIGERD, "00000099000000000001", Actor("https://x.example\nvals=1", "sub 1"), "geweigerd", Reden.NIVEAU_TE_LAAG, "c-1"),
            )
        } finally {
            logger.detachAppender(appender)
        }

        val regel = appender.list.single().formattedMessage
        assertThat(regel).isEqualTo("beveiligingsevent type=login_geweigerd oin=00000099000000000001 actor=https://x.example_vals_1|sub_1 uitkomst=geweigerd reden=niveau_te_laag correlatie=c-1")
    }
}