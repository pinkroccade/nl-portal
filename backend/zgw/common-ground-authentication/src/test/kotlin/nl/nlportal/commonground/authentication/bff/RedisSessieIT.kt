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

import io.lettuce.core.RedisClient
import io.lettuce.core.RedisURI
import io.lettuce.core.codec.ByteArrayCodec
import io.lettuce.core.codec.RedisCodec
import io.lettuce.core.codec.StringCodec
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.TestMethodOrder
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.boot.test.context.assertj.AssertableReactiveWebApplicationContext
import org.springframework.data.redis.core.ReactiveStringRedisTemplate
import org.springframework.data.redis.serializer.RedisSerializer
import org.springframework.session.ReactiveSessionRepository
import org.springframework.session.Session
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import java.time.Duration
import java.util.Date

/**
 * De Redis-kant van de BFF tegen de echte Redis uit de compose (zelfde image, ACL en opstartopdracht): sessie-ID's, TTL op elke
 * sleutel, eenmaligheid over twee app-instanties, de allowlist van de sessieserializer, de ACL en het ontbreken van persistentie.
 */
@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class RedisSessieIT {
    private lateinit var redis: RedisTestInstantie

    @BeforeAll
    fun start() {
        redis = RedisTestInstantie()
    }

    @AfterAll
    fun stop() {
        redis.close()
    }

    private fun uri(wachtwoord: String?) =
        RedisURI
            .builder()
            .withHost(redis.host)
            .withPort(redis.poort)
            .apply { wachtwoord?.let { withAuthentication("nlportal", it.toCharArray()) } }
            .build()

    private fun <T> instantie(actie: (AssertableReactiveWebApplicationContext) -> T): T {
        var resultaat: T? = null
        redis.runner().run { context ->
            assertThat(context).hasNotFailed()
            resultaat = actie(context)
        }
        @Suppress("UNCHECKED_CAST")
        return resultaat as T
    }

    @Suppress("UNCHECKED_CAST")
    private fun AssertableReactiveWebApplicationContext.sessies() = getBean(ReactiveSessionRepository::class.java) as ReactiveSessionRepository<Session>

    private fun AssertableReactiveWebApplicationContext.template() = getBean(ReactiveStringRedisTemplate::class.java)

    private fun AssertableReactiveWebApplicationContext.opslag() = getBean(EenmaligeOpslag::class.java)

    private fun AssertableReactiveWebApplicationContext.bewaar(
        attributen: Map<String, Any> = mapOf("nlp.tenant" to "00000099000000000001"),
        inactiviteit: Duration = Duration.ofMinutes(30),
    ): String =
        sessies()
            .createSession()
            .flatMap { sessie ->
                sessie.maxInactiveInterval = inactiviteit
                attributen.forEach { (naam, waarde) -> sessie.setAttribute(naam, waarde) }
                sessies().save(sessie).thenReturn(sessie.id)
            }.block()!!

    @Test
    fun `een sessie-ID heeft 43 tekens base64url, 256 bit`() {
        instantie { context ->
            val ids = (1..20).map { context.bewaar() }.toSet()

            assertThat(ids).hasSize(20)
            assertThat(ids).allMatch { it.matches(Regex("[A-Za-z0-9_-]{43}")) }
        }
    }

    @Test
    fun `een bewaarde sessie is terug te lezen met haar attributen`() {
        instantie { context ->
            val id = context.bewaar(mapOf("nlp.tenant" to "00000099000000000001", "nlp.aangemaakt" to 1_700_000_000_000L))

            val sessie = context.sessies().findById(id).block()!!

            assertThat(sessie.getAttribute<String>("nlp.tenant")).isEqualTo("00000099000000000001")
            assertThat(sessie.getAttribute<Long>("nlp.aangemaakt")).isEqualTo(1_700_000_000_000L)
        }
    }

    @Test
    fun `elke sleutel in Redis heeft een TTL`() {
        instantie { context ->
            context.bewaar()
            context.opslag().zet("nlp:flow:ttl-test", "x", Duration.ofMinutes(5)).block()

            val sleutels = beheer("--scan").lines().filter { it.isNotBlank() }
            assertThat(sleutels).anyMatch { it.startsWith("spring:session:") }.anyMatch { it == "nlp:flow:ttl-test" }
            sleutels.forEach { sleutel ->
                val ttl = beheer("TTL", sleutel).trim().toLong()
                // -1 = sleutel zonder TTL (de fout waar deze test op let); -2 = de sleutel is tussen SCAN en TTL net verlopen (ook goed).
                assertThat(ttl).describedAs("TTL van %s", sleutel).isNotEqualTo(-1L)
            }
        }
    }

    @Test
    fun `een pre-auth-waarde is eenmalig, ook over twee app-instanties`() {
        val a = redis.runner()
        val b = redis.runner()
        a.run { ctxA ->
            b.run { ctxB ->
                repeat(25) { n ->
                    val sleutel = "nlp:flow:replay-$n"
                    ctxA.opslag().zet(sleutel, "geheim", Duration.ofMinutes(1)).block()

                    val uitkomsten =
                        Flux
                            .merge(ctxA.opslag().neem(sleutel).map { "A" }, ctxB.opslag().neem(sleutel).map { "B" })
                            .collectList()
                            .block()!!

                    assertThat(uitkomsten).describedAs("neem bij %s", sleutel).hasSize(1)
                    assertThat(ctxA.opslag().neem(sleutel).block()).isNull()
                    assertThat(ctxB.opslag().lees(sleutel).block()).isNull()
                }
            }
        }
    }

    private fun AssertableReactiveWebApplicationContext.register() = getBean(OidcSessieRegister::class.java)

    private fun AssertableReactiveWebApplicationContext.verwerker() = BackchannelLogoutVerwerker(opslag(), register(), sessies())

    private fun logoutToken(
        sid: String,
        jti: String,
    ) = GeldigLogoutToken("00000099000000000001", "https://idp.test/realms/bosrand", sid, "gebruiker-1", jti)

    @Test
    fun `back-channel logout op de ene instantie beeindigt de sessie van de andere, en een jti-replay op de andere is geweigerd`() {
        val a = redis.runner()
        val b = redis.runner()
        a.run { ctxA ->
            b.run { ctxB ->
                val sessieId = ctxA.bewaar()
                val ander = ctxA.bewaar(mapOf("nlp.tenant" to "00000099000000000002"))
                ctxA.register().registreer("00000099000000000001", "sid-ha", sessieId, Duration.ofMinutes(5)).block()
                ctxA.register().registreer("00000099000000000001", "sid-ha", ander, Duration.ofMinutes(5)).block()
                assertThat(ctxA.sessies().findById(sessieId).block()).isNotNull()

                assertThat(ctxB.verwerker().verwerk(logoutToken("sid-ha", "jti-1"), Duration.ofHours(1)).block()).describedAs("alleen de sessie van de eigen tenant").isEqualTo(1L)

                assertThat(ctxA.sessies().findById(sessieId).block()).describedAs("sessie weg, gezien vanaf instantie A").isNull()
                assertThat(ctxA.sessies().findById(ander).block()).describedAs("sessie van een andere tenant blijft").isNotNull()
                assertThatThrownBy { ctxA.verwerker().verwerk(logoutToken("sid-ha", "jti-1"), Duration.ofHours(1)).block() }.isInstanceOf(LogoutTokenFout::class.java)
                assertThat(ctxA.verwerker().verwerk(logoutToken("sid-ha", "jti-2"), Duration.ofHours(1)).block()).describedAs("het register is geleegd").isEqualTo(0L)
            }
        }
    }

    @Test
    fun `het register en de jti-sleutel hebben een TTL en een nieuwe login op dezelfde sid kan naast een oude staan`() {
        instantie { context ->
            context.register().registreer("00000099000000000001", "sid-ttl", "a", Duration.ofMinutes(5)).block()
            context.register().registreer("00000099000000000001", "sid-ttl", "b", Duration.ofMinutes(5)).block()
            context.verwerker().verwerk(logoutToken("sid-onbekend", "jti-ttl"), Duration.ofHours(1)).block()

            assertThat(beheer("TTL", "nlp:sid:00000099000000000001:sid-ttl").trim().toLong()).isPositive()
            assertThat(beheer("TTL", "nlp:logout-jti:00000099000000000001:jti-ttl").trim().toLong()).isPositive()
            assertThat(
                context
                    .register()
                    .neem("00000099000000000001", "sid-ttl")
                    .collectList()
                    .block(),
            ).containsExactlyInAnyOrder("a", "b")
        }
    }

    @Test
    fun `een sessie van een nieuwe login op een bestaande sessie (nieuw sessie-ID) werkt met de ACL`() {
        instantie { context ->
            val id = context.bewaar()
            val sessie = context.sessies().findById(id).block()!!
            val nieuw = sessie.changeSessionId()

            context.sessies().save(sessie).block()

            assertThat(context.sessies().findById(nieuw).block()).isNotNull()
            assertThat(context.sessies().findById(id).block()).isNull()
        }
    }

    @Test
    fun `lezen en verwijderen werken tegen Redis en de waarde verloopt`() {
        instantie { context ->
            val opslag = context.opslag()
            opslag.zet("nlp:flow:les", "waarde", Duration.ofMinutes(1)).block()
            assertThat(opslag.lees("nlp:flow:les").block()).isEqualTo("waarde")
            opslag.verwijder("nlp:flow:les").block()
            assertThat(opslag.lees("nlp:flow:les").block()).isNull()

            opslag.zet("nlp:flow:kort", "waarde", Duration.ofMillis(200)).block()
            Mono.delay(Duration.ofMillis(400)).block()
            assertThat(opslag.neem("nlp:flow:kort").block()).isNull()
        }
    }

    @Test
    fun `de sessieserializer weigert een vreemd type bij het opslaan`() {
        instantie { context ->
            val sessie = context.sessies().createSession().block()!!
            sessie.setAttribute("vreemd", Date())

            assertThatThrownBy { context.sessies().save(sessie).block() }.hasStackTraceContaining("Niet-toegestane sessiewaarde").hasStackTraceContaining("java.util.Date")
        }
    }

    @Test
    fun `de sessieserializer weigert een vreemd type bij het lezen`() {
        instantie { context ->
            val id = context.bewaar()
            // een aanvaller (of een oude versie) schrijft een Java-geserialiseerd object in het attribuut
            val kwaadaardig = RedisSerializer.java().serialize(Date())!!
            val client = RedisClient.create()
            client.connect(RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE), uri(redis.wachtwoord)).use {
                it.sync().hset("spring:session:sessions:$id", "sessionAttr:vreemd", kwaadaardig)
            }
            client.shutdown()

            assertThatThrownBy { context.sessies().findById(id).block() }.hasStackTraceContaining("Niet-toegestane sessiewaarde")
        }
    }

    @Test
    fun `de ACL-gebruiker werkt op de eigen sleutels en niet daarbuiten`() {
        instantie { context ->
            val template = context.template()
            template.opsForValue().set("nlp:acl", "ja", Duration.ofMinutes(1)).block()
            assertThat(template.opsForValue().get("nlp:acl").block()).isEqualTo("ja")

            assertThatThrownBy { template.opsForValue().set("ander:sleutel", "nee", Duration.ofMinutes(1)).block() }.hasStackTraceContaining("NOPERM")
            assertThatThrownBy { template.execute { it.serverCommands().flushAll() }.blockFirst() }.hasStackTraceContaining("NOPERM")
        }
    }

    @Test
    fun `een teller zonder TTL (een onderbroken telling) krijgt bij de volgende telling alsnog een TTL en blokkeert niet blijvend`() {
        instantie { context ->
            val sleutel = "nlp:limiet:test:zonder-ttl"
            // De fout waar het om gaat: het proces viel uit tussen INCR en EXPIRE, dus er staat een teller zonder TTL boven de limiet.
            beheer("SET", sleutel, "40")
            assertThat(beheer("TTL", sleutel).trim()).isEqualTo("-1")

            val stand = context.opslag().tel(sleutel, Duration.ofMinutes(1)).block()

            assertThat(stand).isEqualTo(41L)
            assertThat(beheer("TTL", sleutel).trim().toLong()).describedAs("de volgende telling heelt de teller").isPositive()
        }
    }

    @Test
    fun `het venster van een teller loopt vanaf de eerste telling en wordt door een volgende telling niet verlengd`() {
        instantie { context ->
            val sleutel = "nlp:limiet:test:venster"
            context.opslag().tel(sleutel, Duration.ofSeconds(10)).block()
            Thread.sleep(1_200)

            context.opslag().tel(sleutel, Duration.ofSeconds(10)).block()

            assertThat(beheer("PTTL", sleutel).trim().toLong()).describedAs("EXPIRE NX verlengt een bestaande TTL niet").isLessThan(9_000)
        }
    }

    @Test
    fun `gelijktijdige tellingen geven elk een eigen stand en de sleutel krijgt een TTL`() {
        instantie { context ->
            val sleutel = "nlp:limiet:test:race"

            val standen =
                Flux
                    .range(0, 200)
                    .flatMap({ context.opslag().tel(sleutel, Duration.ofMinutes(1)) }, 32)
                    .collectList()
                    .block()!!

            assertThat(standen).containsExactlyInAnyOrderElementsOf((1L..200L).toList())
            assertThat(beheer("TTL", sleutel).trim().toLong()).isPositive()
        }
    }

    @Test
    fun `de tombstone van een beeindigde sid heeft een TTL, geldt per tenant en verloopt`() {
        instantie { context ->
            val register = context.register()
            register.markeerBeeindigd("00000099000000000001", "sid-uit", Duration.ofMinutes(5)).block()

            assertThat(register.isBeeindigd("00000099000000000001", "sid-uit").block()).isTrue()
            assertThat(register.isBeeindigd("00000099000000000002", "sid-uit").block()).describedAs("een andere tenant").isFalse()
            assertThat(register.isBeeindigd("00000099000000000001", "andere-sid").block()).isFalse()
            assertThat(beheer("TTL", "nlp:sid-uit:00000099000000000001:sid-uit").trim().toLong()).isPositive()

            register.markeerBeeindigd("00000099000000000001", "sid-kort", Duration.ofMillis(300)).block()
            Mono.delay(Duration.ofMillis(600)).block()
            assertThat(register.isBeeindigd("00000099000000000001", "sid-kort").block()).isFalse()
        }
    }

    @Test
    fun `registreren zet een TTL op de set en een back-channel logout op de ene instantie maakt een login op de andere onmogelijk`() {
        val a = redis.runner()
        val b = redis.runner()
        a.run { ctxA ->
            b.run { ctxB ->
                ctxA.register().registreer("00000099000000000001", "sid-race", "s1", Duration.ofMinutes(5)).block()
                assertThat(beheer("TTL", "nlp:sid:00000099000000000001:sid-race").trim().toLong()).isPositive()

                // de logout (instantie B) zet de tombstone en leegt het register
                assertThat(ctxB.verwerker().verwerk(logoutToken("sid-race", "jti-race"), Duration.ofHours(1)).block()).isNotNull()

                // een login die daarna registreert (instantie A) ziet de tombstone
                assertThat(ctxA.register().isBeeindigd("00000099000000000001", "sid-race").block()).isTrue()
            }
        }
    }

    @Test
    fun `de geheugengauge leest INFO memory met de ACL van de backend en kent de maxmemory van de compose`() {
        instantie { context ->
            val meting = context.getBean(RedisGeheugenMeting::class.java).meting()

            assertThat(meting).describedAs("INFO memory moet via de ACL werken").isNotNull()
            assertThat(meting!!.maximum).describedAs("maxmemory 256mb uit de compose").isEqualTo(256L * 1024 * 1024)
            assertThat(meting.verhouding).isBetween(0.0, 1.0)
        }
    }

    @Test
    fun `de ACL is een allowlist, alleen de commando's van Spring Session en de eenmalige opslag`() {
        instantie { context ->
            listOf(
                listOf("KEYS", "*"),
                listOf("SCAN", "0"),
                listOf("CONFIG", "GET", "maxmemory"),
                listOf("EVAL", "return 1", "0"),
                listOf("FLUSHDB"),
                listOf("SUBSCRIBE", "kanaal"),
                listOf("ACL", "LIST"),
                listOf("SAVE"),
            ).forEach { assertThat(cli(*it.toTypedArray())).describedAs(it.first()).contains("NOPERM") }
            assertThat(cli("INCR", "ander:teller")).contains("NOPERM")
            context.opslag().tel("nlp:acl:teller", Duration.ofMinutes(1)).block()
            assertThat(cli("INCR", "nlp:acl:teller").trim()).isEqualTo("2")
        }
    }

    @Test
    fun `de healthcheck van de compose werkt met het wachtwoord uit REDISCLI_AUTH`() {
        val uitvoer =
            redis.container
                .execInContainer("sh", "-c", "REDISCLI_AUTH='${redis.wachtwoord}' redis-cli --user nlportal --no-auth-warning ping")
                .stdout
        assertThat(uitvoer).contains("PONG")
    }

    @Test
    fun `de default-gebruiker en een fout wachtwoord worden geweigerd`() {
        val client = RedisClient.create()
        assertThatThrownBy { client.connect(uri(null)).sync().ping() }.hasStackTraceContaining("NOAUTH")
        assertThatThrownBy { client.connect(uri("fout")).sync().ping() }.hasStackTraceContaining("WRONGPASS")
        client.shutdown()
    }

    @Test
    @Order(Int.MAX_VALUE)
    fun `na een herstart van Redis is er niets bewaard, want er is geen persistentie`() {
        assertThat(cli("SET", "nlp:persistentie", "x")).contains("OK")
        assertThat(cli("GET", "nlp:persistentie")).contains("x")

        redis.container.dockerClient
            .restartContainerCmd(redis.container.containerId)
            .exec()
        val tot = System.nanoTime() + Duration.ofSeconds(30).toNanos()
        while (!cli("PING").contains("PONG") && System.nanoTime() < tot) Thread.sleep(250)

        assertThat(cli("PING")).contains("PONG")
        assertThat(cli("EXISTS", "nlp:persistentie").trim()).isEqualTo("0")
    }

    private fun cli(vararg opdracht: String): String = redis.container.execInContainer("redis-cli", "--user", "nlportal", "--pass", redis.wachtwoord, "--no-auth-warning", *opdracht).stdout

    /** De testgebruiker met alle rechten (alleen in de testinstantie), voor wat de allowlist van `nlportal` niet toelaat. */
    private fun beheer(vararg opdracht: String): String = redis.container.execInContainer("redis-cli", "--user", "toets", "--pass", "x", "--no-auth-warning", *opdracht).stdout
}