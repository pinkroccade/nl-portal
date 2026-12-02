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
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

/** De beoordeling is zuiver numeriek en draait op elk besturingssysteem; alleen het lezen van een echt bestand is POSIX-gebonden. */
class SleutelRechtenTest {
    private val oin = "00000099000000000001"

    // Het proces draait als uid 1001 met primaire groep 1001 en aanvullende groep 2000 (de fsGroup van een pod).
    private val proces = ProcesIdentiteit(1001, setOf(1001, 2000))

    private fun bestand(
        rechten: String,
        uid: Long = 1001,
        gid: Long = 1001,
    ) = SleutelBestand(PosixFilePermissions.fromString(rechten), uid, gid)

    @Test
    fun `alleen de eigenaar mag erbij`() {
        assertThat(SleutelRechten.bezwaar(bestand("rw-------"), proces)).isNull()
        assertThat(SleutelRechten.bezwaar(bestand("r--------"), proces)).isNull()
    }

    @Test
    fun `de Kubernetes-secretmount (root-eigen, 0440, groep is de fsGroup) is toegestaan`() {
        assertThat(SleutelRechten.bezwaar(bestand("r--r-----", uid = 0, gid = 2000), proces)).isNull()
        assertThat(SleutelRechten.bezwaar(bestand("r--r-----", uid = 0, gid = 1001), proces)).isNull()
    }

    @Test
    fun `een willekeurige uid zonder naam in passwd werkt omdat er niet op naam wordt vergeleken`() {
        val willekeurig = ProcesIdentiteit(1000670000, setOf(0, 1000670000))
        assertThat(SleutelRechten.bezwaar(bestand("rw-------", uid = 1000670000, gid = 0), willekeurig)).isNull()
    }

    @Test
    fun `een root-eigen 0400 bestand is onleesbaar voor een proces dat geen root is`() {
        assertThat(SleutelRechten.bezwaar(bestand("r--------", uid = 0, gid = 0), proces)).contains("niet leesbaar")
    }

    @Test
    fun `root zelf mag een root-eigen 0400 bestand lezen`() {
        assertThat(SleutelRechten.bezwaar(bestand("r--------", uid = 0, gid = 0), ProcesIdentiteit(0, setOf(0)))).isNull()
    }

    @Test
    fun `rechten voor anderen, of groep-schrijf of -uitvoer, zijn te ruim`() {
        listOf("rw----r--", "rw-----w-", "rw------x", "rw-rw----", "rw---x---", "rw-r--r--").forEach {
            assertThat(SleutelRechten.bezwaar(bestand(it), proces)).describedAs(it).isNotNull()
        }
        assertThat(SleutelRechten.bezwaar(bestand("rw-r--r--"), proces)).contains("iedereen")
        assertThat(SleutelRechten.bezwaar(bestand("rw-rw----"), proces)).contains("groep")
    }

    @Test
    fun `groepsleesrecht voor een groep waar het proces geen lid van is wordt geweigerd`() {
        assertThat(SleutelRechten.bezwaar(bestand("r--r-----", uid = 0, gid = 9999), proces)).contains("groep")
    }

    @Test
    fun `een bestand van een andere eigenaar dan het proces of root wordt geweigerd`() {
        assertThat(SleutelRechten.bezwaar(bestand("rw-------", uid = 4242), proces)).contains("eigenaar")
    }

    @Test
    fun `een bezwaar noemt de tenant en de reden, en buiten ontwikkeling weigert het opstarten`() {
        val bezwaar = SleutelRechten.bezwaar(bestand("rw-r--r--"), proces)

        assertThatThrownBy { SleutelRechten.beoordeel(oin, bezwaar, weiger = true) }
            .hasMessageContaining(oin)
            .hasMessageContaining("iedereen")
        assertThatCode { SleutelRechten.beoordeel(oin, bezwaar, weiger = false) }.doesNotThrowAnyException()
        assertThatCode { SleutelRechten.beoordeel(oin, null, weiger = true) }.doesNotThrowAnyException()
    }

    @Test
    fun `een echt bestand wordt gelezen en getoetst en de melding noemt het pad niet`(
        @TempDir map: Path,
    ) {
        // Alleen het lezen van een echt bestand vraagt POSIX; de beoordeling hierboven draait overal.
        assumeTrue(Files.getFileStore(map).supportsFileAttributeView("posix"), "geen POSIX-rechten op dit bestandssysteem")
        val bestand = Files.writeString(map.resolve("sleutel.jwk"), "{}")
        Files.setPosixFilePermissions(bestand, PosixFilePermissions.fromString("rw-r--r--"))

        assertThatThrownBy { SleutelRechten.controleer(bestand, oin, weiger = true) }
            .hasMessageContaining(oin)
            .hasMessageContaining("iedereen")
            .hasMessageNotContaining(map.toString())

        Files.setPosixFilePermissions(bestand, PosixFilePermissions.fromString("rw-------"))
        assertThatCode { SleutelRechten.controleer(bestand, oin, weiger = true) }.doesNotThrowAnyException()
    }
}
