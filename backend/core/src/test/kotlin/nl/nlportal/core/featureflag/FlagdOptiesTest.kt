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

import dev.openfeature.contrib.providers.flagd.FlagdOptions
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.core.io.ClassPathResource

class FlagdOptiesTest {
    @Test
    fun `zonder init timeout geldt de standaard van de flagd-provider`() {
        val opties = FeatureFlagAutoConfiguration.flagdOpties(FeatureFlagProperties(), "vlaggen.json")

        assertEquals(FlagdOptions.builder().build().deadline, opties.deadline)
    }

    @Test
    fun `het meegeleverde flagbestand wordt naar een leesbaar bestandspad gekopieerd`() {
        val pad = Path.of(FeatureFlagAutoConfiguration.bundledFlagFile())

        val verwacht = ClassPathResource("feature-flags/default.flagd.json").inputStream.use { it.readAllBytes() }
        assertTrue(pad.fileName.toString().startsWith("nl-portal-feature-flags"))
        assertTrue(pad.fileName.toString().endsWith(".flagd.json"))
        assertTrue(verwacht.isNotEmpty())
        assertArrayEquals(verwacht, Files.readAllBytes(pad))
    }

    @Test
    fun `de init timeout is instelbaar`() {
        val properties = FeatureFlagProperties().apply { initTimeoutMs = 30_000 }

        val opties = FeatureFlagAutoConfiguration.flagdOpties(properties, "vlaggen.json")

        assertEquals(30_000, opties.deadline)
    }
}