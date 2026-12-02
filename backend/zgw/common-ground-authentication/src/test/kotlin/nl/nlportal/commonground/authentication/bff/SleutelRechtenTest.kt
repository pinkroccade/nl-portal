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

class SleutelRechtenTest {
    private fun rechten(tekst: String) = PosixFilePermissions.fromString(tekst)

    @Test
    fun `alleen de eigenaar mag erbij`() {
        assertThat(SleutelRechten.bezwaar(rechten("rw-------"), "app", "app")).isNull()
        assertThat(SleutelRechten.bezwaar(rechten("r--------"), "app", "app")).isNull()
        assertThat(SleutelRechten.bezwaar(rechten("r--------"), "root", "app")).isNull()
    }

    @Test
    fun `rechten voor groep of anderen zijn te ruim`() {
        listOf("rw-r-----", "rw----r--", "rw-rw----", "rw---x---", "rw------x").forEach {
            assertThat(SleutelRechten.bezwaar(rechten(it), "app", "app")).describedAs(it).contains("te ruim")
        }
    }

    @Test
    fun `een bestand van een andere eigenaar dan het proces of root wordt geweigerd`() {
        assertThat(SleutelRechten.bezwaar(rechten("rw-------"), "ander", "app")).contains("eigenaar")
    }

    @Test
    fun `buiten ontwikkeling weigert een te ruim bestand het opstarten, in ontwikkeling is het een waarschuwing`(
        @TempDir map: Path,
    ) {
        assumeTrue(Files.getFileStore(map).supportsFileAttributeView("posix"), "geen POSIX-rechten op dit bestandssysteem")
        val bestand = Files.writeString(map.resolve("sleutel.jwk"), "{}")
        Files.setPosixFilePermissions(bestand, rechten("rw-r--r--"))

        assertThatThrownBy { SleutelRechten.controleer(bestand, "00000099000000000001", weiger = true) }
            .hasMessageContaining("00000099000000000001")
            .hasMessageContaining("te ruim")
            .hasMessageNotContaining(map.toString())
        assertThatCode { SleutelRechten.controleer(bestand, "00000099000000000001", weiger = false) }.doesNotThrowAnyException()

        Files.setPosixFilePermissions(bestand, rechten("rw-------"))
        assertThatCode { SleutelRechten.controleer(bestand, "00000099000000000001", weiger = true) }.doesNotThrowAnyException()
    }
}