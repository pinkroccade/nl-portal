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
package nl.nlportal.core.fout

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class BekendeFoutExceptionTest {
    private val fout =
        object : BekendeFout {
            override val code = "TESTFOUT_ONBEKEND"
            override val melding = "Dit is een bekende fout."
        }

    @Test
    fun `het bericht is de vaste melding van de fout en de uitzondering heeft geen oorzaak`() {
        val uitzondering = BekendeFoutException(fout)

        assertEquals(fout.melding, uitzondering.message)
        assertSame(fout, uitzondering.fout)
        assertNull(uitzondering.cause)
    }
}