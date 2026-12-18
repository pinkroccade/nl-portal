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

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.CancellationException

class KoppelingFaalbeleidTest {
    private fun fout(status: Int) =
        KoppelingException(
            "zaken",
            KoppelingFoutsoort.BRON_PROBLEEM,
            KoppelingProblem(title = "t", status = status),
        )

    @Test
    fun `een 404 van de bron is geen resultaat`() {
        val uitkomst = runBlocking { nietGevondenAlsNull<String> { throw fout(404) } }

        assertThat(uitkomst).isNull()
    }

    @Test
    fun `een gevonden waarde komt ongewijzigd terug`() {
        assertThat(runBlocking { nietGevondenAlsNull { "zaak" } }).isEqualTo("zaak")
    }

    @Test
    fun `een andere bronstatus dan 404 wordt doorgegeven`() {
        listOf(400, 401, 403, 500, 503).forEach { status ->
            assertThatThrownBy { runBlocking { nietGevondenAlsNull<String> { throw fout(status) } } }
                .isInstanceOf(KoppelingException::class.java)
                .extracting { (it as KoppelingException).status }
                .isEqualTo(status)
        }
    }

    @Test
    fun `een gesynthetiseerde fout zonder 404 wordt doorgegeven`() {
        assertThatThrownBy { runBlocking { nietGevondenAlsNull<String> { throw KoppelingException.gesynthetiseerd("zaken", KoppelingFoutsoort.TIMEOUT) } } }
            .isInstanceOf(KoppelingException::class.java)
    }

    @Test
    fun `een andere fout dan een koppelingsfout wordt doorgegeven`() {
        assertThatThrownBy { runBlocking { nietGevondenAlsNull<String> { throw IllegalStateException("kapot") } } }
            .isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `een geannuleerde aanroep wordt doorgelaten`() {
        assertThatThrownBy { runBlocking { nietGevondenAlsNull<String> { throw CancellationException("geannuleerd") } } }
            .isInstanceOf(CancellationException::class.java)
    }

    @Test
    fun `een lijst slaat een mislukte bron over en markeert dat`() {
        val uitkomst =
            runBlocking {
                lijstZonderMislukteBronnen(listOf(1, 2, 3)) { if (it == 2) throw fout(503) else it * 10 }
            }

        assertThat(uitkomst.items).containsExactly(10, 30)
        assertThat(uitkomst.overgeslagen).isEqualTo(1)
        assertThat(uitkomst.isOnvolledig).isTrue()
    }

    @Test
    fun `een lijst zonder fouten is volledig`() {
        val uitkomst = runBlocking { lijstZonderMislukteBronnen(listOf(1, 2)) { it } }

        assertThat(uitkomst.items).containsExactly(1, 2)
        assertThat(uitkomst.overgeslagen).isZero()
        assertThat(uitkomst.isOnvolledig).isFalse()
    }

    @Test
    fun `een lege lijst geeft een lege volledige uitkomst`() {
        val uitkomst = runBlocking { lijstZonderMislukteBronnen(emptyList<Int>()) { it } }

        assertThat(uitkomst.items).isEmpty()
        assertThat(uitkomst.isOnvolledig).isFalse()
    }

    @Test
    fun `een lijst laat annulering door in plaats van het item over te slaan`() {
        assertThatThrownBy { runBlocking { lijstZonderMislukteBronnen(listOf(1, 2)) { throw CancellationException("geannuleerd") } } }
            .isInstanceOf(CancellationException::class.java)
    }

    @Test
    fun `een lijst slaat alleen koppelingsfouten over en geeft andere fouten door`() {
        assertThatThrownBy { runBlocking { lijstZonderMislukteBronnen(listOf(1)) { throw IllegalStateException("bug") } } }
            .isInstanceOf(IllegalStateException::class.java)
    }

    // De bron antwoordt pas na een echte suspensie (het netwerk): het faalbeleid werkt ook na het hervatten.
    @Test
    fun `een 404 na een suspensie is geen resultaat`() {
        val uitkomst =
            runBlocking {
                nietGevondenAlsNull<String> {
                    yield()
                    throw fout(404)
                }
            }

        assertThat(uitkomst).isNull()
    }

    @Test
    fun `een andere fout na een suspensie wordt doorgegeven`() {
        assertThatThrownBy {
            runBlocking {
                nietGevondenAlsNull<String> {
                    yield()
                    throw fout(500)
                }
            }
        }.isInstanceOf(KoppelingException::class.java)
    }

    @Test
    fun `een waarde na een suspensie komt ongewijzigd terug`() {
        assertThat(
            runBlocking {
                nietGevondenAlsNull {
                    yield()
                    "zaak"
                }
            },
        ).isEqualTo("zaak")
    }

    @Test
    fun `een lijst slaat een mislukte bron na een suspensie over`() {
        val uitkomst =
            runBlocking {
                lijstZonderMislukteBronnen(listOf(1, 2, 3)) {
                    yield()
                    if (it == 2) throw fout(503) else it * 10
                }
            }

        assertThat(uitkomst.items).containsExactly(10, 30)
        assertThat(uitkomst.overgeslagen).isEqualTo(1)
    }

    @Test
    fun `een lijst geeft een andere fout na een suspensie door`() {
        assertThatThrownBy {
            runBlocking {
                lijstZonderMislukteBronnen(listOf(1)) {
                    yield()
                    throw IllegalStateException("bug")
                }
            }
        }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `een GeenToegangException draagt een vaste melding zonder gegevens van de aanvraag`() {
        assertThat(GeenToegangException().message).isEqualTo("Geen toegang")
    }

    @Test
    fun `een gelukte bron geeft de waarde`() {
        val uitkomst = runBlocking { bronUitkomst("zaken", Duration.ofSeconds(5)) { "zaken" } }

        assertThat((uitkomst as BronUitkomst.Gelukt).waarde).isEqualTo("zaken")
    }

    @Test
    fun `een koppelingsfout is een mislukte bron met dezelfde fout`() {
        val bronfout = fout(500)

        val uitkomst = runBlocking { bronUitkomst<String>("zaken", Duration.ofSeconds(5)) { throw bronfout } }

        assertThat((uitkomst as BronUitkomst.Mislukt).fout).isSameAs(bronfout)
    }

    @Test
    fun `een bron die de deadline overschrijdt is een mislukte bron van soort TIMEOUT en wordt geannuleerd`() {
        var geannuleerd = false
        val uitkomst =
            runBlocking {
                bronUitkomst<String>("zaken", Duration.ofMillis(100)) {
                    try {
                        delay(10_000)
                        "te laat"
                    } finally {
                        geannuleerd = true
                    }
                }
            }

        val fout = (uitkomst as BronUitkomst.Mislukt).fout
        assertThat(fout.soort).isEqualTo(KoppelingFoutsoort.TIMEOUT)
        assertThat(fout.koppeling).isEqualTo("zaken")
        assertThat(geannuleerd).isTrue()
    }

    @Test
    fun `een andere fout dan een koppelingsfout of de deadline gaat door bij een bron`() {
        assertThatThrownBy { runBlocking { bronUitkomst<String>("zaken", Duration.ofSeconds(5)) { throw IllegalStateException("kapot") } } }
            .isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `een annulering van buiten gaat door bij een bron`() {
        assertThatThrownBy { runBlocking { bronUitkomst<String>("zaken", Duration.ofSeconds(5)) { throw CancellationException("geannuleerd") } } }
            .isInstanceOf(CancellationException::class.java)
    }
}