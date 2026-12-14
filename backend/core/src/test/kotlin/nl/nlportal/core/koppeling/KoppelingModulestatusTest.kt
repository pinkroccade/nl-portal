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

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.reactor.ReactorContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import nl.nlportal.core.modulestatus.ApiStatus
import nl.nlportal.core.modulestatus.ModuleStatusRegistry
import nl.nlportal.core.modulestatus.Oorzaak
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.tenancy.TenantContext
import nl.nlportal.core.util.ModuleNotConfiguredException
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.web.reactive.function.client.WebClient
import reactor.util.context.Context
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * De passieve modulestatus (ADR 0029, besluit 4) wordt in core vastgelegd: elke aanroep van een [KoppelingClient] en elke
 * ontbrekende koppeling in het [KoppelingRegister] legt de stand vast per (OIN, module, API). Module is de eerste parameter van
 * `current(module, koppeling)`; API is de naam van de koppeling (zonder tweede parameter de modulenaam).
 */
class KoppelingModulestatusTest {
    private data class Zaak(
        val id: String = "",
    )

    private val bosrand = Oin("00000001234567890000")
    private val wijdeVeld = Oin("00000009876543210000")

    private lateinit var bron: MockWebServer
    private lateinit var andereBron: MockWebServer
    private lateinit var status: ModuleStatusRegistry

    @BeforeEach
    fun start() {
        bron = MockWebServer().apply { start() }
        andereBron = MockWebServer().apply { start() }
        status = ModuleStatusRegistry()
    }

    @AfterEach
    fun stop() {
        listOf(bron, andereBron).forEach { runCatching { it.shutdown() } }
    }

    private fun koppeling(server: MockWebServer) =
        Koppeling().apply {
            url = server.url("").toString().trimEnd('/')
            auth.type = KoppelingAuthType.BEARER
            auth.token = "geheim-token"
        }

    private fun register(
        instellingen: KoppelingResilienceInstellingen = KoppelingResilienceInstellingen(),
        koppelingen: Map<Oin, Map<String, Koppeling>> = mapOf(bosrand to mapOf("zaken" to koppeling(bron))),
    ) = KoppelingRegister.bouw(koppelingen, WebClient.builder(), instellingen, status = status)

    private fun <T> alsTenant(
        oin: Oin = bosrand,
        blok: suspend () -> T,
    ): T = runBlocking(ReactorContext(Context.of(TenantContext.SLEUTEL, oin))) { blok() }

    private fun json(
        body: String,
        status: Int = 200,
    ) = MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body)

    private fun stand(
        oin: Oin = bosrand,
        module: String = "zaken",
        api: String = module,
    ): ApiStatus? =
        status
            .snapshot()
            .firstOrNull { it.module == module }
            ?.oins
            ?.firstOrNull { it.oin == oin.value }
            ?.apis
            ?.firstOrNull { it.api == api }

    private fun assertOnbereikbaar(
        stand: ApiStatus?,
        oorzaak: Oorzaak = Oorzaak.UNREACHABLE,
    ) {
        assertThat(stand).isNotNull
        assertThat(stand!!.bereikbaar).isFalse()
        assertThat(stand.laatsteFout?.oorzaak).isEqualTo(oorzaak)
    }

    /** [herstel]: een succes wist de actuele storing maar bewaart de laatste fout voor de beheerder. */
    private fun assertBereikbaar(
        stand: ApiStatus?,
        herstel: Boolean = false,
    ) {
        assertThat(stand).isNotNull
        assertThat(stand!!.bereikbaar).isTrue()
        if (!herstel) assertThat(stand.laatsteFout).isNull()
    }

    @Test
    fun `een module zonder eerdere stand heeft geen stand, na een aanroep wel`() {
        bron.enqueue(json("""{"id":"z-1"}"""))
        val register = register()
        assertThat(status.snapshot()).isEmpty()

        alsTenant { register.current("zaken").get<Zaak>("/zaken/z-1") }

        assertBereikbaar(stand())
    }

    @ParameterizedTest
    @ValueSource(ints = [400, 404, 422, 429])
    fun `een 4xx van de bron betekent dat de bron bereikbaar is`(code: Int) {
        bron.enqueue(MockResponse().setResponseCode(code))

        runCatching { alsTenant { register().current("zaken").get<Zaak>("/zaken/z-1") } }

        assertBereikbaar(stand())
    }

    @ParameterizedTest
    @ValueSource(ints = [401, 403])
    fun `een 401 of 403 van de bron is toegang geweigerd en geen bereikbare bron`(code: Int) {
        bron.enqueue(MockResponse().setResponseCode(code))

        assertThatThrownBy { alsTenant { register().current("zaken").get<Zaak>("/zaken/z-1") } }.isInstanceOf(KoppelingException::class.java)

        assertOnbereikbaar(stand(), Oorzaak.TOEGANG_GEWEIGERD)
    }

    @ParameterizedTest
    @ValueSource(ints = [500, 502, 503])
    fun `een 5xx van de bron is onbereikbaar`(code: Int) {
        bron.enqueue(MockResponse().setResponseCode(code))

        runCatching { alsTenant { register().current("zaken").get<Zaak>("/zaken/z-1") } }

        assertOnbereikbaar(stand())
    }

    @Test
    fun `een timeout is onbereikbaar`() {
        bron.enqueue(json("""{"id":"traag"}""").setBodyDelay(2, TimeUnit.SECONDS))

        runCatching { alsTenant { register(KoppelingResilienceInstellingen(timeout = Duration.ofMillis(200))).current("zaken").get<Zaak>("/x") } }

        assertOnbereikbaar(stand())
    }

    @Test
    fun `een verbroken verbinding is onbereikbaar`() {
        bron.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        runCatching { alsTenant { register().current("zaken").get<Zaak>("/x") } }

        assertOnbereikbaar(stand())
    }

    @Test
    fun `een onbruikbaar antwoord is onbereikbaar`() {
        bron.enqueue(json("geen json"))

        runCatching { alsTenant { register().current("zaken").get<Zaak>("/x") } }

        assertOnbereikbaar(stand())
    }

    @Test
    fun `een open circuit breaker legt een storing vast, ook als de stand daarvoor bereikbaar was`() {
        repeat(2) { bron.enqueue(MockResponse().setResponseCode(500)) }
        val register = register(KoppelingResilienceInstellingen(vensterGrootte = 2, minimumAanroepen = 2, wachttijdOpen = Duration.ofMinutes(5)))
        repeat(2) { runCatching { alsTenant { register.current("zaken").get<Zaak>("/x") } } }
        status.recordSuccess(bosrand, "zaken", "zaken")

        val open = runCatching { alsTenant { register.current("zaken").get<Zaak>("/x") } }.exceptionOrNull() as KoppelingException

        assertThat(open.soort).isEqualTo(KoppelingFoutsoort.CIRCUIT_OPEN)
        assertOnbereikbaar(stand())
    }

    @Test
    fun `de limiet op gelijktijdige aanroepen legt een storing vast`() {
        bron.enqueue(json("""{"id":"traag"}""").setBodyDelay(1, TimeUnit.SECONDS))
        val register = register(KoppelingResilienceInstellingen(maxGelijktijdig = 1))

        val geweigerd =
            runBlocking {
                val traag =
                    async(ReactorContext(Context.of(TenantContext.SLEUTEL, bosrand)), start = CoroutineStart.UNDISPATCHED) {
                        runCatching { register.current("zaken").get<Zaak>("/x") }
                    }
                assertThat(bron.takeRequest(5, TimeUnit.SECONDS)).isNotNull()
                status.recordSuccess(bosrand, "zaken", "zaken")
                val tweede = runCatching { withContext(ReactorContext(Context.of(TenantContext.SLEUTEL, bosrand))) { register.current("zaken").get<Zaak>("/y") } }
                traag.await()
                tweede.exceptionOrNull() as KoppelingException
            }

        assertThat(geweigerd.soort).isEqualTo(KoppelingFoutsoort.LIMIET)
        // De trage aanroep slaagde daarna weer; de limiet is dus vastgelegd tussen die twee in. Controleer daarom de laatste fout.
        assertThat(stand()?.laatsteFout?.oorzaak).isEqualTo(Oorzaak.UNREACHABLE)
    }

    @Test
    fun `een host-binding legt geen stand vast`() {
        assertThatThrownBy { alsTenant { register().current("zaken").get<Zaak>("http://elders.example/geheim") } }
            .isInstanceOf(KoppelingException::class.java)

        assertThat(status.snapshot()).isEmpty()
    }

    @Test
    fun `de paginalimiet legt geen storing vast`() {
        bron.enqueue(json("""{"count":2,"results":[{"id":"1"}],"next":"${bron.url("/p2")}"}"""))
        val register = register()

        val e = runCatching { alsTenant { register.current("zaken").getAllPages("/zaken", typeReferentie<ResultPage<Zaak>>(), maxPaginas = 1) } }.exceptionOrNull() as KoppelingException

        assertThat(e.soort).isEqualTo(KoppelingFoutsoort.PAGINA_LIMIET)
        assertBereikbaar(stand())
    }

    @Test
    fun `een aanroeper die zelf paginalimiet meldt legt geen storing vast`() {
        bron.enqueue(json("""{"id":"z-1"}"""))
        val register = register()
        val client = alsTenant { register.current("zaken").also { it.get<Zaak>("/zaken/z-1") } }

        assertThat(client.paginaLimietBereikt().soort).isEqualTo(KoppelingFoutsoort.PAGINA_LIMIET)

        assertBereikbaar(stand())
    }

    @Test
    fun `een koppeling die niet bestaat legt NOT_CONFIGURED vast onder de gevraagde module en koppeling`() {
        val register = register()

        assertThatThrownBy { alsTenant { register.current("kvk") } }.isInstanceOf(ModuleNotConfiguredException::class.java)
        assertThatThrownBy { alsTenant { register.current("documenten-api", "tweede") } }.isInstanceOf(ModuleNotConfiguredException::class.java)

        assertOnbereikbaar(stand(module = "kvk"), Oorzaak.NOT_CONFIGURED)
        assertOnbereikbaar(stand(module = "documenten-api", api = "tweede"), Oorzaak.NOT_CONFIGURED)
    }

    @Test
    fun `een tenant zonder koppelingen legt NOT_CONFIGURED vast voor die tenant`() {
        val register = register()

        assertThatThrownBy { alsTenant(wijdeVeld) { register.current("zaken") } }.isInstanceOf(ModuleNotConfiguredException::class.java)

        assertOnbereikbaar(stand(wijdeVeld), Oorzaak.NOT_CONFIGURED)
        assertThat(stand(bosrand)).isNull()
    }

    @Test
    fun `zonder tenant in de context is er geen stand om vast te leggen`() {
        assertThatThrownBy { runBlocking { register().current("kvk") } }.isInstanceOf(nl.nlportal.core.tenancy.TenantContextMissingException::class.java)

        assertThat(status.snapshot()).isEmpty()
    }

    @Test
    fun `de stand is per tenant gescheiden`() {
        bron.enqueue(MockResponse().setResponseCode(500))
        andereBron.enqueue(json("""{"id":"gezond"}"""))
        val register = register(koppelingen = mapOf(bosrand to mapOf("zaken" to koppeling(bron)), wijdeVeld to mapOf("zaken" to koppeling(andereBron))))

        runCatching { alsTenant(bosrand) { register.current("zaken").get<Zaak>("/x") } }
        alsTenant(wijdeVeld) { register.current("zaken").get<Zaak>("/x") }

        assertOnbereikbaar(stand(bosrand))
        assertBereikbaar(stand(wijdeVeld))
    }

    @Test
    fun `module is de eerste parameter en API de koppeling, dus een module met meerdere koppelingen heeft meerdere API's`() {
        bron.enqueue(json("""{"id":"a"}"""))
        bron.enqueue(MockResponse().setResponseCode(500))
        val register = register(koppelingen = mapOf(bosrand to mapOf("documenten-api" to koppeling(bron), "extra-documenten" to koppeling(bron))))

        alsTenant { register.current("documenten-api", "documenten-api").get<Zaak>("/x") }
        runCatching { alsTenant { register.current("documenten-api", "extra-documenten").get<Zaak>("/x") } }

        assertBereikbaar(stand(module = "documenten-api", api = "documenten-api"))
        assertOnbereikbaar(stand(module = "documenten-api", api = "extra-documenten"))
        assertThat(
            status
                .snapshot()
                .single()
                .oins
                .single()
                .apis,
        ).hasSize(2)
    }

    @Test
    fun `muteren en verwijderen leggen de stand ook vast`() {
        bron.enqueue(MockResponse().setResponseCode(500))
        bron.enqueue(MockResponse().setResponseCode(204))
        val register = register()

        runCatching { alsTenant { register.current("zaken").post<Zaak, Zaak>("/zaken", Zaak("a")) } }
        assertOnbereikbaar(stand())
        alsTenant { register.current("zaken").delete("/zaken/1") }

        assertBereikbaar(stand(), herstel = true)
    }

    @Test
    fun `een stroom legt een geslaagde respons en een storing voor de eerste respons vast`() {
        bron.enqueue(MockResponse().setResponseCode(500))
        bron.enqueue(MockResponse().setHeader("Content-Type", "application/octet-stream").setBody("inhoud"))
        val register = register()

        runCatching { alsTenant { register.current("zaken").getStream("/download").toList() } }
        assertOnbereikbaar(stand())
        alsTenant {
            register
                .current("zaken")
                .getStream("/download")
                .toList()
                .forEach {
                    org.springframework.core.io.buffer.DataBufferUtils
                        .release(it)
                }
        }

        assertBereikbaar(stand(), herstel = true)
    }
}