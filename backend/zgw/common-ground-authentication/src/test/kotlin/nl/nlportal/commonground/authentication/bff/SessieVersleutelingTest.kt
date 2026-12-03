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
import java.util.Base64

class SessieVersleutelingTest {
    private val sleutel = ByteArray(32) { (it + 1).toByte() }
    private val cipher = SessieVersleuteling(sleutel)
    private val sessieId = "sessie-a"
    private val oin = "00000099000000000001"
    private val klaar = """{"nummer":"999993653","subject":"sub-1"}"""

    @Test
    fun `een versleutelde waarde komt onder dezelfde sessie en tenant terug`() {
        val versleuteld = cipher.versleutel(klaar, sessieId, oin)

        assertThat(cipher.ontsleutel(versleuteld, sessieId, oin)).isEqualTo(klaar)
    }

    @Test
    fun `de uitvoer bevat geen leesbaar nummer, ook niet als base64-decodeerbare tekst`() {
        val versleuteld = cipher.versleutel(klaar, sessieId, oin)
        val ruw = String(Base64.getUrlDecoder().decode(versleuteld), Charsets.ISO_8859_1)

        assertThat(versleuteld).doesNotContain("999993653")
        assertThat(ruw).doesNotContain("999993653").doesNotContain("sub-1")
    }

    @Test
    fun `elke versleuteling gebruikt een eigen nonce`() {
        assertThat(cipher.versleutel(klaar, sessieId, oin)).isNotEqualTo(cipher.versleutel(klaar, sessieId, oin))
    }

    @Test
    fun `de uitvoer begint met een versiebyte`() {
        val ruw = Base64.getUrlDecoder().decode(cipher.versleutel(klaar, sessieId, oin))

        assertThat(ruw[0]).isEqualTo(1.toByte())
    }

    @Test
    fun `een waarde onder een ander sessie-ID wordt geweigerd`() {
        val versleuteld = cipher.versleutel(klaar, sessieId, oin)

        assertThat(cipher.ontsleutel(versleuteld, "sessie-b", oin)).isNull()
    }

    @Test
    fun `een waarde onder een andere tenant wordt geweigerd`() {
        val versleuteld = cipher.versleutel(klaar, sessieId, oin)

        assertThat(cipher.ontsleutel(versleuteld, sessieId, "00000099000000000002")).isNull()
    }

    @Test
    fun `gemanipuleerde ciphertext wordt geweigerd`() {
        val ruw = Base64.getUrlDecoder().decode(cipher.versleutel(klaar, sessieId, oin))
        ruw[ruw.size - 1] = (ruw[ruw.size - 1].toInt() xor 1).toByte()
        val gemanipuleerd = Base64.getUrlEncoder().withoutPadding().encodeToString(ruw)

        assertThat(cipher.ontsleutel(gemanipuleerd, sessieId, oin)).isNull()
    }

    @Test
    fun `een onbekende versie, afgekapte of leesbare invoer en een andere sleutel worden geweigerd`() {
        val versleuteld = cipher.versleutel(klaar, sessieId, oin)
        val ruw = Base64.getUrlDecoder().decode(versleuteld).also { it[0] = 2 }

        assertThat(cipher.ontsleutel(Base64.getUrlEncoder().withoutPadding().encodeToString(ruw), sessieId, oin)).isNull()
        assertThat(cipher.ontsleutel("AQID", sessieId, oin)).isNull()
        assertThat(cipher.ontsleutel(klaar, sessieId, oin)).isNull()
        assertThat(SessieVersleuteling(ByteArray(32) { 9 }).ontsleutel(versleuteld, sessieId, oin)).isNull()
    }

    @Test
    fun `een sleutel die geen 256 bit is wordt geweigerd`() {
        assertThatThrownBy { SessieVersleuteling(ByteArray(16)) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `zonder geconfigureerde sleutel weigert buiten ontwikkeling het opstarten`() {
        assertThatThrownBy { SessieVersleuteling.uitConfiguratie(null, ontwikkeling = false) }.isInstanceOf(IllegalStateException::class.java)
        assertThatThrownBy { SessieVersleuteling.uitConfiguratie("  ", ontwikkeling = false) }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `zonder geconfigureerde sleutel geldt in ontwikkeling een willekeurige sleutel per proces`() {
        val een = SessieVersleuteling.uitConfiguratie(null, ontwikkeling = true)
        val ander = SessieVersleuteling.uitConfiguratie(null, ontwikkeling = true)

        assertThat(een.ontsleutel(een.versleutel(klaar, sessieId, oin), sessieId, oin)).isEqualTo(klaar)
        assertThat(ander.ontsleutel(een.versleutel(klaar, sessieId, oin), sessieId, oin)).isNull()
    }

    @Test
    fun `een geconfigureerde sleutel moet base64 van 32 byte zijn`() {
        val goed = Base64.getEncoder().encodeToString(sleutel)

        assertThat(SessieVersleuteling.uitConfiguratie(goed, ontwikkeling = false).ontsleutel(cipher.versleutel(klaar, sessieId, oin), sessieId, oin)).isEqualTo(klaar)
        assertThatThrownBy { SessieVersleuteling.uitConfiguratie("geen base64!", ontwikkeling = false) }.isInstanceOf(IllegalStateException::class.java)
        assertThatThrownBy { SessieVersleuteling.uitConfiguratie(Base64.getEncoder().encodeToString(ByteArray(16)), ontwikkeling = true) }.isInstanceOf(IllegalStateException::class.java)
    }

    private val sleutelTwee = ByteArray(32) { (it + 50).toByte() }

    private fun ring(
        actief: Int,
        vararg sleutels: Pair<Int, ByteArray>,
    ) = SessieVersleuteling(actief, sleutels.toMap())

    @Test
    fun `een waarde onder een oude sleutelversie ontsleutelt nog nadat een nieuwe actieve sleutel is toegevoegd`() {
        val oud = ring(1, 1 to sleutel).versleutel(klaar, sessieId, oin)
        val na = ring(2, 1 to sleutel, 2 to sleutelTwee)

        assertThat(na.ontsleutel(oud, sessieId, oin)).isEqualTo(klaar)
    }

    @Test
    fun `nieuwe waarden krijgen de actieve versie en ontsleutelen niet zonder die sleutel`() {
        val na = ring(2, 1 to sleutel, 2 to sleutelTwee)
        val nieuw = na.versleutel(klaar, sessieId, oin)

        assertThat(Base64.getUrlDecoder().decode(nieuw)[0]).isEqualTo(2.toByte())
        assertThat(na.ontsleutel(nieuw, sessieId, oin)).isEqualTo(klaar)
        assertThat(ring(1, 1 to sleutel).ontsleutel(nieuw, sessieId, oin)).isNull()
    }

    @Test
    fun `een versie die niet in de sleutelring zit geeft null`() {
        val onder3 = ring(3, 3 to sleutelTwee).versleutel(klaar, sessieId, oin)

        assertThat(ring(2, 1 to sleutel, 2 to sleutelTwee).ontsleutel(onder3, sessieId, oin)).isNull()
    }

    @Test
    fun `een ongeldige sleutelring weigert bij opstarten`() {
        assertThatThrownBy { ring(1, 2 to sleutel) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { ring(0, 0 to sleutel) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { ring(256, 256 to sleutel) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { ring(1, 1 to sleutel, 2 to ByteArray(8)) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    private fun instelling(
        versie: Int,
        sleutel: ByteArray,
        actief: Boolean,
    ) = SessieSleutelInstelling(versie, Base64.getEncoder().encodeToString(sleutel), actief)

    @Test
    fun `een geconfigureerde sleutellijst kiest de actieve en behoudt de oudere om te lezen`() {
        val lijst = listOf(instelling(1, sleutel, false), instelling(2, sleutelTwee, true))
        val ringCipher = SessieVersleuteling.uitConfiguratie(null, false, lijst)

        assertThat(Base64.getUrlDecoder().decode(ringCipher.versleutel(klaar, sessieId, oin))[0]).isEqualTo(2.toByte())
        assertThat(ringCipher.ontsleutel(cipher.versleutel(klaar, sessieId, oin), sessieId, oin)).isEqualTo(klaar)
    }

    @Test
    fun `een ongeldige sleutellijst weigert met een melding zonder sleuteldelen`() {
        val goed = instelling(1, sleutel, true)
        val enkelvoudig = Base64.getEncoder().encodeToString(sleutel)
        val gevallen =
            listOf(
                listOf(goed, instelling(1, sleutelTwee, false)) to null,
                listOf(instelling(1, sleutel, false)) to null,
                listOf(goed, instelling(2, sleutelTwee, true)) to null,
                listOf(SessieSleutelInstelling(1, "geen base64!", true)) to null,
                listOf(instelling(1, ByteArray(16), true)) to null,
                listOf(instelling(300, sleutel, true)) to null,
                listOf(goed) to enkelvoudig,
            )
        gevallen.forEach { (lijst, enkel) ->
            assertThatThrownBy { SessieVersleuteling.uitConfiguratie(enkel, false, lijst) }
                .isInstanceOf(IllegalStateException::class.java)
                .message()
                .doesNotContain(enkelvoudig)
                .doesNotContain(Base64.getEncoder().encodeToString(sleutelTwee))
        }
    }

    @Test
    fun `een lege sleutellijst met de enkelvoudige property blijft versie 1`() {
        val enkelvoudig = SessieVersleuteling.uitConfiguratie(Base64.getEncoder().encodeToString(sleutel), false, emptyList())

        assertThat(Base64.getUrlDecoder().decode(enkelvoudig.versleutel(klaar, sessieId, oin))[0]).isEqualTo(1.toByte())
    }
}