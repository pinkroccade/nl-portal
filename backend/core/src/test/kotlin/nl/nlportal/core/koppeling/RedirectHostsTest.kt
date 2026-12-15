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
package nl.nlportal.core.koppeling

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import kotlinx.coroutines.runBlocking
import nl.nlportal.core.tenancy.Omgevingstype
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.testing.TestTenants
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.slf4j.LoggerFactory

class RedirectHostsTest {
    private val hosts = listOf("pay.example.nl", "localhost:8443")
    private val logger = LoggerFactory.getLogger(RedirectHosts::class.java) as Logger
    private val appender = ListAppender<ILoggingEvent>()

    @BeforeEach
    fun start() {
        appender.start()
        logger.addAppender(appender)
        logger.level = Level.TRACE
    }

    @AfterEach
    fun stop() {
        logger.detachAppender(appender)
    }

    private fun toets(
        url: String?,
        omgeving: Omgevingstype = Omgevingstype.PRODUCTIE,
    ) = RedirectHosts.toets("betaling", url, hosts, omgeving)

    @Test
    fun `een https-url naar een host uit de lijst gaat ongewijzigd door`() {
        assertThat(toets("https://pay.example.nl/checkout/abc?x=1")).isEqualTo("https://pay.example.nl/checkout/abc?x=1")
    }

    @Test
    fun `de hostnaam wordt zonder hoofdletterverschil vergeleken`() {
        assertThat(toets("https://PAY.Example.NL/checkout")).isEqualTo("https://PAY.Example.NL/checkout")
    }

    @Test
    fun `een host met een poort moet met die poort in de lijst staan`() {
        assertThat(toets("https://localhost:8443/x")).isEqualTo("https://localhost:8443/x")
        assertThrows<KoppelingException> { toets("https://localhost:9999/x") }
        assertThrows<KoppelingException> { toets("https://pay.example.nl:8443/x") }
        assertThrows<KoppelingException> { toets("https://localhost/x") }
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "https://evil.example.com/x",
            "https://pay.example.nl.evil.com/x",
            "https://evil.com/pay.example.nl",
            "http://pay.example.nl/x",
            "https://gebruiker:wachtwoord@pay.example.nl/x",
            "https://pay.example.nl@evil.com/x",
            "https://pay.example.nl\\@evil.com/x",
            "https:/\\evil.com",
            "https://evil.com#@pay.example.nl",
            "https://evil.com?@pay.example.nl",
            "https://pay.example.nl./",
            "https://pay%2eexample.nl/",
            "https://[::1]/",
            "https://pay.example.nl\t/",
            " https://pay.example.nl/",
            "https://pay.example.nl/\n",
            "https://pay.example.nl:0/",
            "javascript:alert(1)",
            "//pay.example.nl/x",
            "/relatief",
            "niet te parsen %%",
            "",
        ],
    )
    fun `een url buiten de lijst, zonder https, met gebruikersinformatie of onparseerbaar wordt geweigerd zonder de url te noemen`(url: String) {
        val fout = assertThrows<KoppelingException> { toets(url) }

        assertThat(fout.soort).isEqualTo(KoppelingFoutsoort.HOST_BINDING)
        assertThat(fout.koppeling).isEqualTo("betaling")
        assertThat(fout.message).doesNotContain("evil").doesNotContain("wachtwoord").doesNotContain("pay.example.nl")
        assertThat(fout.problem.toString()).doesNotContain("evil").doesNotContain("wachtwoord").doesNotContain("pay.example.nl")
        val regel = appender.list.single().formattedMessage
        assertThat(regel)
            .contains("betaling")
            .contains(fout.correlatieId)
            .doesNotContain("evil")
            .doesNotContain("wachtwoord")
            .doesNotContain("pay.example.nl")
    }

    @Test
    fun `een ontbrekende url wordt geweigerd`() {
        assertThrows<KoppelingException> { toets(null) }
    }

    @Test
    fun `http naar localhost mag alleen in ontwikkeling`() {
        val lokaal = RedirectHosts.toets("betaling", "http://localhost:8443/x", hosts, Omgevingstype.ONTWIKKELING)

        assertThat(lokaal).isEqualTo("http://localhost:8443/x")
        assertThrows<KoppelingException> { RedirectHosts.toets("betaling", "http://localhost:8443/x", hosts, Omgevingstype.TEST) }
        assertThrows<KoppelingException> { RedirectHosts.toets("betaling", "http://localhost:8443/x", hosts, Omgevingstype.PRODUCTIE) }
    }

    @Test
    fun `http naar een andere host dan localhost mag ook in ontwikkeling niet`() {
        assertThrows<KoppelingException> { RedirectHosts.toets("betaling", "http://pay.example.nl/x", hosts, Omgevingstype.ONTWIKKELING) }
    }

    @Test
    fun `een geldige lijst heeft geen overtredingen`() {
        assertThat(RedirectHosts.valideer("redirectHosts", listOf("pay.example.nl", "localhost:8443", "a-b.c1.nl"))).isEmpty()
    }

    @Test
    fun `een lege lijst wordt geweigerd`() {
        assertThat(RedirectHosts.valideer("redirectHosts", emptyList()).map { it.pad }).containsExactly("redirectHosts")
    }

    @ParameterizedTest
    @ValueSource(strings = ["https://pay.example.nl", "pay.example.nl/pad", "*.example.nl", "*", "Pay.Example.nl", "pay.example.nl:", "pay.example.nl:99999", "pay.example.nl:0", "pay.example.nl:065", "", " pay.example.nl", "user@pay.example.nl", "pay_x.nl", "-pay.nl", "pay..nl"])
    fun `een ongeldige hostnaam wordt geweigerd zonder de waarde te noemen`(waarde: String) {
        val overtredingen = RedirectHosts.valideer("redirectHosts", listOf("pay.example.nl", waarde))

        assertThat(overtredingen.map { it.pad }).containsExactly("redirectHosts[1]")
        assertThat(overtredingen.single().bericht).doesNotContain(waarde.ifBlank { "geen-lege-waarde" })
    }

    @Test
    fun `de reden in de log volgt de soort afwijking`() {
        val verwacht =
            mapOf(
                "https://%%/x" to "onbruikbare-url",
                "niet te parsen %%" to "ongeldige-tekens",
                "https://gebruiker@pay.example.nl/x" to "gebruikersinformatie",
                "http://pay.example.nl/x" to "schema",
                "https://evil.example.com/x" to "host-niet-in-lijst",
            )

        verwacht.forEach { (url, reden) ->
            appender.list.clear()
            assertThrows<KoppelingException> { toets(url) }

            assertThat(appender.list.single().formattedMessage).contains("reden $reden,")
        }
    }

    @Test
    fun `de hoogste poort is geldig en een poort daarboven niet`() {
        assertThat(RedirectHosts.valideer("h", listOf("pay.example.nl:65535", "pay.example.nl:1"))).isEmpty()
        assertThat(RedirectHosts.valideer("h", listOf("pay.example.nl:65536")).map { it.pad }).containsExactly("h[0]")
    }

    @Test
    fun `met een tenantdirectory volgt het omgevingstype uit de tenantcontext`() {
        val tenant = TestTenants.tenant(modules = emptyMap()).copy(omgevingstype = Omgevingstype.ONTWIKKELING)
        val directory = TestTenants.directory(tenant)
        val http = "http://localhost:8443/x"

        val toegestaan = TestTenants.metTenant(tenant.oin) { RedirectHosts.toets("betaling", http, hosts, directory) }
        val andereTenant = TestTenants.directory(TestTenants.tenant(modules = emptyMap()))

        assertThat(toegestaan).isEqualTo(http)
        assertThrows<KoppelingException> { TestTenants.metTenant(tenant.oin) { RedirectHosts.toets("betaling", http, hosts, andereTenant) } }
        assertThrows<TenantContextMissingException> { runBlocking { RedirectHosts.toets("betaling", http, hosts, directory) } }
    }

    @Test
    fun `de standaardpoort 443 telt onder https als geen poort, in url en lijst`() {
        assertThat(toets("https://pay.example.nl:443/x")).isEqualTo("https://pay.example.nl:443/x")
        assertThat(RedirectHosts.toets("betaling", "https://pay.example.nl/x", listOf("pay.example.nl:443"), Omgevingstype.PRODUCTIE)).isEqualTo("https://pay.example.nl/x")
        assertThrows<KoppelingException> { toets("https://pay.example.nl:444/x") }
    }

    @Test
    fun `het schema wordt zonder hoofdletterverschil vergeleken`() {
        assertThat(toets("HTTPS://pay.example.nl/x")).isEqualTo("HTTPS://pay.example.nl/x")
        assertThrows<KoppelingException> { toets("HTTP://pay.example.nl/x") }
    }

    @Test
    fun `een context komt in de ene logregel`() {
        assertThrows<KoppelingException> { RedirectHosts.toets("betaling", "https://evil.com/", hosts, Omgevingstype.PRODUCTIE, "hostedCheckoutId=abc") }

        assertThat(appender.list.single().formattedMessage).endsWith(", hostedCheckoutId=abc")
    }
}