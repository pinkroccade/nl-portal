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
package nl.nlportal.zakenapi.client

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ZgwVersieMatrixTest {
    @Test
    fun `elke ondersteunde ZGW-versie noemt voor ZRC, ZTC en DRC minstens een componentversie`() {
        ZgwVersieMatrix.ondersteundeVersies.forEach { versie ->
            ZgwComponent.entries.forEach { component ->
                assertThat(ZgwVersieMatrix.componentversies(versie, component)).describedAs("$versie $component").isNotEmpty
            }
        }
    }

    @Test
    fun `versie 1_5 is ondersteund, ook met een patchnummer, en een andere versie of een onleesbare waarde niet`() {
        assertThat(ZgwVersieMatrix.isOndersteund("1.5")).isTrue
        assertThat(ZgwVersieMatrix.isOndersteund("1.5.0")).isTrue
        assertThat(ZgwVersieMatrix.isOndersteund("1.4")).isFalse
        assertThat(ZgwVersieMatrix.isOndersteund("9.9")).isFalse
        assertThat(ZgwVersieMatrix.isOndersteund("geheim")).isFalse
    }

    @Test
    fun `een niet-ondersteunde versie heeft geen componentversies en geen controle`() {
        assertThat(ZgwVersieMatrix.componentversies("9.9", ZgwComponent.ZRC)).isEmpty()
        assertThat(ZgwVersieMatrix.apiVersieControle("9.9", ZgwComponent.ZRC)).isNull()
    }

    @Test
    fun `de controle voor een component draagt de componentversies van de matrix`() {
        val controle = ZgwVersieMatrix.apiVersieControle("1.5", ZgwComponent.ZTC)

        assertThat(controle?.component).isEqualTo("ZTC")
        assertThat(controle?.ondersteund).isEqualTo(ZgwVersieMatrix.componentversies("1.5", ZgwComponent.ZTC))
    }
}