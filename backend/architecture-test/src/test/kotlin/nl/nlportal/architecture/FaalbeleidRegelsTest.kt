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
package nl.nlportal.architecture

import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** De faalbeleidsregels op de echte code. Het bewijs dat ze een overtreding vangen staat in [FaalbeleidRegelsProofTest]. */
class FaalbeleidRegelsTest {
    private val classes =
        ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("nl.nlportal")

    @Test
    fun `no class outside core catches a KoppelingException, except the ratchet list`() {
        FaalbeleidRegels.production.noCatchOfKoppelingException().check(classes)
    }

    @Test
    fun `no service throws a ResponseStatusException, except the ratchet list`() {
        FaalbeleidRegels.production.noResponseStatusExceptionInServices().check(classes)
    }

    @Test
    fun `only enums implement BekendeFout`() {
        FaalbeleidRegels.production.alleenEnumsImplementerenBekendeFout().check(classes)
    }

    @Test
    fun `every entry on a ratchet list still has a violation`() {
        assertThat(FaalbeleidRegels.production.verouderd(classes)).isEmpty()
    }
}