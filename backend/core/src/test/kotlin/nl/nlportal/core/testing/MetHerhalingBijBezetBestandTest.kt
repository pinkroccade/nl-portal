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
package nl.nlportal.core.testing

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileSystemException
import java.nio.file.NoSuchFileException

class MetHerhalingBijBezetBestandTest {
    @Test
    fun `een tijdelijk geweigerde toegang wordt herhaald tot het lukt`() {
        var pogingen = 0

        metHerhalingBijBezetBestand(maxPogingen = 5, pauze = {}) {
            pogingen++
            if (pogingen < 3) throw AccessDeniedException("module-flags.flagd.json")
        }

        assertThat(pogingen).isEqualTo(3)
    }

    @Test
    fun `een blijvend geweigerde toegang geeft na het maximum aan pogingen de oorspronkelijke fout`() {
        var pogingen = 0

        assertThatThrownBy {
            metHerhalingBijBezetBestand(maxPogingen = 5, pauze = {}) {
                pogingen++
                throw AccessDeniedException("module-flags.flagd.json")
            }
        }.isInstanceOf(FileSystemException::class.java)
            .hasMessageContaining("na 5 pogingen")
            .hasCauseInstanceOf(AccessDeniedException::class.java)

        assertThat(pogingen).isEqualTo(5)
    }

    @Test
    fun `een andere fout wordt niet herhaald`() {
        var pogingen = 0

        assertThatThrownBy {
            metHerhalingBijBezetBestand(pauze = {}) {
                pogingen++
                throw NoSuchFileException("module-flags.flagd.json")
            }
        }.isInstanceOf(NoSuchFileException::class.java)

        assertThat(pogingen).isEqualTo(1)
    }

    @Test
    fun `tussen twee pogingen wordt gepauzeerd`() {
        var pauzes = 0
        var pogingen = 0

        metHerhalingBijBezetBestand(pauze = { pauzes++ }) {
            pogingen++
            if (pogingen < 4) throw AccessDeniedException("x")
        }

        assertThat(pauzes).isEqualTo(3)
    }

    @Test
    fun `een sharing violation wordt herhaald`() {
        var pogingen = 0

        metHerhalingBijBezetBestand(maxPogingen = 5, pauze = {}) {
            pogingen++
            if (pogingen < 2) throw FileSystemException("a", null, "Het proces heeft geen toegang tot het bestand omdat het door een ander proces wordt gebruikt")
        }

        assertThat(pogingen).isEqualTo(2)
    }

    @Test
    fun `een niet-ondersteunde atomaire verplaatsing wordt niet herhaald`() {
        var pogingen = 0

        assertThatThrownBy {
            metHerhalingBijBezetBestand(pauze = {}) {
                pogingen++
                throw AtomicMoveNotSupportedException("a", "b", "x")
            }
        }.isInstanceOf(AtomicMoveNotSupportedException::class.java)

        assertThat(pogingen).isEqualTo(1)
    }
}