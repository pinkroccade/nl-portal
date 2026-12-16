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
package nl.nlportal.core.featureflag

import dev.openfeature.sdk.ImmutableContext
import dev.openfeature.sdk.OpenFeatureAPI
import dev.openfeature.sdk.Reason
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest

/**
 * Stelt vast (#669) dat de flagd-provider in bestandsmodus een flag met `metadata` gewoon evalueert en de metadata als
 * `flagMetadata` teruggeeft. De catalogus leest het bestand zelf (de `flags:check`-taak); dit bewijst dat de metadata de
 * evaluatie niet verstoort en dat de SDK haar zou kunnen tonen.
 */
@SpringBootTest(
    properties = [
        "nl-portal.feature-flags.file=src/test/resources/feature-flags/tenant-targeting.flagd.json",
    ],
)
class FlagMetadataTest {
    @Test
    fun `een flag met metadata wordt geevalueerd en geeft de metadata terug`() {
        val details =
            OpenFeatureAPI
                .getInstance()
                .client
                .getBooleanDetails("ops.frontend.message-count", false, ImmutableContext("00000099000000000001"))

        assertEquals(Reason.TARGETING_MATCH.toString(), details.reason)
        assertEquals("platformteam", details.flagMetadata.getString("owner"))
        assertEquals("ops", details.flagMetadata.getString("type"))
    }
}