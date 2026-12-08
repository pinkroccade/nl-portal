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
package nl.nlportal.afval.graphql

import nl.nlportal.afval.service.AfvalService
import nl.nlportal.afval.tenant.AfvalConfiguratie
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock

/** [AfvalQuery.afvalContactUrl] (ticket #1003) tegen een tenantdirectory: de sleutel `modules.afval` is optioneel. */
internal class AfvalQueryTest {
    private val afvalService = mock<AfvalService>()
    private val burger = mock<PortalAuthentication>()

    @Test
    fun `een tenant zonder modules afval geeft null`() {
        val query = AfvalQuery(afvalService) { TestTenants.directory(TestTenants.tenant()) }

        assertThat(TestTenants.metTenant { query.afvalContactUrl(burger) }).isNull()
    }

    @Test
    fun `een tenant met modules afval zonder contactUrl geeft null`() {
        val query = AfvalQuery(afvalService) { TestTenants.directory(TestTenants.tenant(modules = mapOf("afval" to AfvalConfiguratie()))) }

        assertThat(TestTenants.metTenant { query.afvalContactUrl(burger) }).isNull()
    }

    @Test
    fun `afvalContactUrl geeft de contactUrl van de tenant van het request`() {
        val query =
            AfvalQuery(afvalService) {
                TestTenants.directory(
                    TestTenants.tenant(modules = mapOf("afval" to AfvalConfiguratie(contactUrl = "https://www.example.nl/contact"))),
                    TestTenants.tenant(oin = TestTenants.WIJDE_VELD, modules = mapOf("afval" to AfvalConfiguratie(contactUrl = "https://www.andersgemeente.nl/vraag"))),
                )
            }

        assertThat(TestTenants.metTenant(TestTenants.BOSRAND) { query.afvalContactUrl(burger) }).isEqualTo("https://www.example.nl/contact")
        assertThat(TestTenants.metTenant(TestTenants.WIJDE_VELD) { query.afvalContactUrl(burger) }).isEqualTo("https://www.andersgemeente.nl/vraag")
    }
}