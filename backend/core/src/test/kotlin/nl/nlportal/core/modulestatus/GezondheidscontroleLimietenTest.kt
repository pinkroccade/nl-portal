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
package nl.nlportal.core.modulestatus

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Duration

class GezondheidscontroleLimietenTest {
    @Test
    fun `de standaard is elke 30 seconden met een timeout van 5 seconden en een drempel van drie`() {
        val standaard = GezondheidscontroleProperties()

        assertThat(standaard.enabled).isTrue()
        assertThat(standaard.interval).isEqualTo(Duration.ofSeconds(30))
        assertThat(standaard.timeout).isEqualTo(Duration.ofSeconds(5))
        assertThat(standaard.drempel).isEqualTo(3)
    }

    @Test
    fun `een onzinnige instelling weigert het opstarten`() {
        assertThatThrownBy { GezondheidscontroleProperties(interval = Duration.ZERO) }.hasMessageContaining("interval")
        assertThatThrownBy { GezondheidscontroleProperties(timeout = Duration.ofSeconds(-1)) }.hasMessageContaining("timeout")
        assertThatThrownBy { GezondheidscontroleProperties(drempel = 0) }.hasMessageContaining("drempel")
    }
}