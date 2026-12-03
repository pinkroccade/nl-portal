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

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.session.ReactiveMapSessionRepository
import reactor.core.publisher.Mono
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** De volgorde van de verwerking (#551): de `jti` pas na een geslaagde verwijdering, zodat een herhaling na een fout niet als replay wordt geweigerd. */
class BackchannelLogoutVerwerkerTest {
    private val klok = MutableClock()
    private val oin = "00000099000000000001"
    private val opslag = GeheugenEenmaligeOpslag(klok)
    private val register = GeheugenOidcSessieRegister(klok)
    private val faalNog = AtomicBoolean(false)

    private val sessies =
        object : ReactiveMapSessionRepository(ConcurrentHashMap()) {
            override fun deleteById(id: String): Mono<Void> = if (faalNog.get()) Mono.error(IllegalStateException("Redis weg")) else super.deleteById(id)
        }

    private val verwerker = BackchannelLogoutVerwerker(opslag, register, sessies)
    private val token = GeldigLogoutToken(oin, "https://idp.test/realms/bosrand", "sid-1", "gebruiker-1", "jti-1")

    private fun sessieAanmaken(): String {
        val sessie = sessies.createSession().block()!!
        sessie.setAttribute(SessieAttributen.TENANT, oin)
        sessies.save(sessie).block()
        register.registreer(oin, "sid-1", sessie.id, Duration.ofHours(1)).block()
        return sessie.id
    }

    @Test
    fun `faalt de verwijdering, dan staat de jti niet vast en is een herhaling geen replay, en houdt de tombstone de sessie buiten`() {
        val id = sessieAanmaken()
        faalNog.set(true)

        assertThatThrownBy { verwerker.verwerk(token, Duration.ofHours(1)).block() }.hasMessageContaining("Redis weg")

        assertThat(opslag.lees("nlp:logout-jti:$oin:jti-1").block()).describedAs("de jti is niet vastgelegd").isNull()
        assertThat(register.isBeeindigd(oin, "sid-1").block()).describedAs("de tombstone staat al").isTrue()
        assertThat(sessies.findById(id).block()).describedAs("de sessie bestaat nog; de sessiebewaking beëindigt hem via de tombstone").isNotNull()

        // De IdP herhaalt het token (de storing is voorbij): dat is geen replay.
        faalNog.set(false)
        assertThat(verwerker.verwerk(token, Duration.ofHours(1)).block()).isNotNull()
        assertThat(opslag.lees("nlp:logout-jti:$oin:jti-1").block()).describedAs("nu is hij vastgelegd").isNotNull()
        assertThatThrownBy { verwerker.verwerk(token, Duration.ofHours(1)).block() }.isInstanceOf(LogoutTokenFout::class.java)
    }

    @Test
    fun `een geslaagde verwerking beeindigt de sessie en legt de jti vast`() {
        faalNog.set(false)
        val id = sessieAanmaken()

        assertThat(verwerker.verwerk(token, Duration.ofHours(1)).block()).isEqualTo(1L)

        assertThat(sessies.findById(id).block()).isNull()
        assertThat(opslag.lees("nlp:logout-jti:$oin:jti-1").block()).isNotNull()
    }
}