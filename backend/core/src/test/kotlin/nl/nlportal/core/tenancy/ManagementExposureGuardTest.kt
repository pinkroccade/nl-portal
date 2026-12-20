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
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.mock.env.MockEnvironment

/** Seam: de actuator-configuratie zoals de runtime die leest; elke afwijking weigert het opstarten. */
class ManagementExposureGuardTest {
    private fun omgeving(vararg waarden: Pair<String, String>) = MockEnvironment().also { env -> waarden.forEach { env.setProperty(it.first, it.second) } }

    private fun fouten(vararg waarden: Pair<String, String>) = ManagementExposureGuard(omgeving(*waarden)).controleer()

    @Test
    fun `een eigen managementpoort met health en modulestatus is goed`() {
        assertThat(
            fouten("server.port" to "8080", "management.server.port" to "8091", "management.endpoints.web.exposure.include" to "health, modulestatus"),
        ).isEmpty()
    }

    @Test
    fun `zonder managementpoort weigert het opstarten`() {
        assertThat(fouten("server.port" to "8080"))
            .hasSize(1)
            .first()
            .asString()
            .contains("management.server.port is niet ingesteld")
    }

    @Test
    fun `een managementpoort gelijk aan de applicatiepoort weigert het opstarten`() {
        assertThat(fouten("server.port" to "8080", "management.server.port" to "8080")).hasSize(1)
    }

    @Test
    fun `willekeurige poorten in tests (0) zijn toegestaan`() {
        assertThat(fouten("server.port" to "0", "management.server.port" to "0")).isEmpty()
    }

    @Test
    fun `refresh, restart en een wildcard in de exposure weigeren het opstarten`() {
        for (exposure in listOf("health,refresh", "RESTART", "*", "health, Refresh ,modulestatus")) {
            assertThat(fouten("management.server.port" to "8091", "management.endpoints.web.exposure.include" to exposure))
                .describedAs(exposure)
                .hasSize(1)
        }
    }

    @Test
    fun `het opstarten faalt met alle fouten in de melding`() {
        assertThatThrownBy { ManagementExposureGuard(omgeving("management.endpoints.web.exposure.include" to "refresh")).afterPropertiesSet() }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("management.server.port")
            .hasMessageContaining("refresh")
    }

    @Test
    fun `de lijstvorm van de exposure telt ook`() {
        assertThat(
            fouten(
                "management.server.port" to "8091",
                "management.endpoints.web.exposure.include[0]" to "health",
                "management.endpoints.web.exposure.include[1]" to "refresh",
            ),
        ).hasSize(1)
        assertThat(fouten("management.server.port" to "8091", "management.endpoints.web.exposure.include[0]" to "*")).hasSize(1)
        assertThat(fouten("management.server.port" to "8091", "management.endpoints.web.exposure.include[0]" to "health")).isEmpty()
    }

    @Test
    fun `zonder server-port geldt 8080 en een managementpoort 8080 wordt geweigerd`() {
        assertThat(fouten("management.server.port" to "8080")).hasSize(1)
        assertThat(fouten("management.server.port" to "8091")).isEmpty()
    }

    @Test
    fun `beheer-mtls zonder TLS op de managementpoort weigert het opstarten`() {
        assertThat(fouten("management.server.port" to "8091", "nl-portal.beheer.mtls" to "true", "management.server.ssl.trust-store" to "x"))
            .hasSize(1)
            .first()
            .asString()
            .contains("nl-portal.beheer.mtls")
    }

    @Test
    fun `beheer-mtls met TLS maar zonder clientcertificaat-optie weigert het opstarten`() {
        for (clientAuth in listOf(null, "none")) {
            val waarden =
                listOfNotNull(
                    "management.server.port" to "8091",
                    "nl-portal.beheer.mtls" to "true",
                    "management.server.ssl.enabled" to "true",
                    clientAuth?.let { "management.server.ssl.client-auth" to it },
                    "management.server.ssl.trust-store" to "x",
                )
            assertThat(fouten(*waarden.toTypedArray())).describedAs("client-auth=$clientAuth").hasSize(1)
        }
    }

    @Test
    fun `beheer-mtls met TLS en client-auth want of need is goed`() {
        for (clientAuth in listOf("want", "need", "WANT")) {
            assertThat(
                fouten(
                    "management.server.port" to "8091",
                    "nl-portal.beheer.mtls" to "true",
                    "management.server.ssl.enabled" to "true",
                    "management.server.ssl.client-auth" to clientAuth,
                    "management.server.ssl.bundle" to "beheer",
                    "spring.ssl.bundle.pem.beheer.truststore.certificate" to "classpath:ca.pem",
                ),
            ).describedAs(clientAuth).isEmpty()
        }
    }

    private fun mtlsMet(vararg extra: Pair<String, String>) =
        arrayOf(
            "management.server.port" to "8091",
            "nl-portal.beheer.mtls" to "true",
            "management.server.ssl.enabled" to "true",
            "management.server.ssl.client-auth" to "want",
            *extra,
        )

    @Test
    fun `beheer-mtls zonder truststore voor de clientcertificaten weigert het opstarten (anders geldt de JVM-standaard)`() {
        assertThat(fouten(*mtlsMet()))
            .hasSize(1)
            .first()
            .asString()
            .contains("truststore")
        assertThat(fouten(*mtlsMet("management.server.ssl.bundle" to "beheer"))).hasSize(1)
        assertThat(fouten(*mtlsMet("management.server.ssl.bundle" to "beheer", "spring.ssl.bundle.pem.beheer.keystore.certificate" to "x"))).hasSize(1)
    }

    @Test
    fun `beheer-mtls met een truststore in de bundel of een eigen trust-store is goed`() {
        assertThat(fouten(*mtlsMet("management.server.ssl.bundle" to "b", "spring.ssl.bundle.jks.b.truststore.location" to "file:ca.p12"))).isEmpty()
        assertThat(fouten(*mtlsMet("management.server.ssl.bundle" to "b", "spring.ssl.bundle.pem.b.truststore.certificate" to "file:ca.pem"))).isEmpty()
        assertThat(fouten(*mtlsMet("management.server.ssl.trust-store" to "file:ca.p12"))).isEmpty()
    }

    @Test
    fun `zonder beheer-mtls is TLS op de managementpoort niet nodig`() {
        assertThat(fouten("management.server.port" to "8091", "nl-portal.beheer.mtls" to "false")).isEmpty()
    }
}