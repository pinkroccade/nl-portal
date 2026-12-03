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
package nl.nlportal.core.tenancy

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.mock.env.MockEnvironment

/**
 * Seam: TLS naar Redis. Over die verbinding gaan de sessies met de identiteit; buiten ontwikkeling en test staat TLS dus verplicht aan.
 */
class RedisTlsGuardTest {
    private fun fouten(
        vararg typen: Omgevingstype,
        ssl: String? = null,
        url: String? = null,
    ) = RedisTlsGuard(
        MockEnvironment().also { env ->
            ssl?.let { env.setProperty("spring.data.redis.ssl.enabled", it) }
            url?.let { env.setProperty("spring.data.redis.url", it) }
        },
    ) { typen.toList() }.controleer()

    @Test
    fun `productie of acceptatie zonder TLS weigert het opstarten`() {
        for (type in listOf(Omgevingstype.PRODUCTIE, Omgevingstype.ACCEPTATIE)) {
            assertThat(fouten(type, ssl = "false")).describedAs(type.waarde).hasSize(1)
        }
    }

    @Test
    fun `een enkele productietenant tussen ontwikkeltenants is genoeg om te weigeren`() {
        assertThat(fouten(Omgevingstype.ONTWIKKELING, Omgevingstype.PRODUCTIE, ssl = "false")).hasSize(1)
    }

    @Test
    fun `met TLS aan, expliciet of standaard, is elke omgeving goed`() {
        assertThat(fouten(Omgevingstype.PRODUCTIE, ssl = "true")).isEmpty()
        assertThat(fouten(Omgevingstype.PRODUCTIE)).isEmpty()
        assertThat(fouten(Omgevingstype.ACCEPTATIE, url = "rediss://redis:6379")).isEmpty()
    }

    @Test
    fun `een redis-url zonder TLS telt als TLS uit`() {
        assertThat(fouten(Omgevingstype.PRODUCTIE, url = "redis://gebruiker:geheim@redis:6379")).hasSize(1)
    }

    @Test
    fun `test en ontwikkeling mogen zonder TLS`() {
        assertThat(fouten(Omgevingstype.TEST, Omgevingstype.ONTWIKKELING, ssl = "false")).isEmpty()
    }

    @Test
    fun `zonder tenants valt niets te weigeren`() {
        assertThat(fouten(ssl = "false")).isEmpty()
    }

    @Test
    fun `de melding noemt geen host of wachtwoord uit de url`() {
        val melding = fouten(Omgevingstype.PRODUCTIE, url = "redis://gebruiker:geheim@redis.intern:6379").single()
        assertThat(melding).doesNotContain("geheim").doesNotContain("redis.intern").contains("spring.data.redis.ssl.enabled")
    }

    @Test
    fun `afterPropertiesSet gooit bij een fout`() {
        val guard = RedisTlsGuard(MockEnvironment().withProperty("spring.data.redis.ssl.enabled", "false")) { listOf(Omgevingstype.PRODUCTIE) }
        assertThatThrownBy { guard.afterPropertiesSet() }.isInstanceOf(IllegalStateException::class.java)
        assertThatCode {
            RedisTlsGuard(MockEnvironment().withProperty("spring.data.redis.ssl.enabled", "false")) { listOf(Omgevingstype.TEST) }.afterPropertiesSet()
        }.doesNotThrowAnyException()
    }
}