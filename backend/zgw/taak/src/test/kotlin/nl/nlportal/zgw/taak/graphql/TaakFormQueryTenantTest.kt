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
package nl.nlportal.zgw.taak.graphql

import kotlinx.coroutines.reactor.ReactorContext
import kotlinx.coroutines.test.runTest
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.util.ModuleNotConfiguredException
import nl.nlportal.form.graphql.FormDefinition
import nl.nlportal.form.service.FormDefinitionObjectTypeException
import nl.nlportal.form.service.ObjectsApiFormDefinitionService
import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.zgw.taak.domain.TaakForm
import nl.nlportal.zgw.taak.domain.TaakFormulierV2
import nl.nlportal.zgw.taak.domain.TaakV2
import nl.nlportal.zgw.taak.service.TaakService
import nl.nlportal.zgw.taak.tenant.TaakConfiguratie
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.web.server.ResponseStatusException
import tools.jackson.databind.node.JsonNodeFactory
import java.util.UUID

/** Het objecttype van formulierdefinities komt uit `modules.taak` van de tenant van het verzoek, nooit uit runtimebrede configuratie. */
class TaakFormQueryTenantTest {
    private val typeBosrand = "http://objecten.bosrand.example/api/v2/objecttypes/1"
    private val typeWijdeVeld = "http://objecten.wijdeveld.example/api/v2/objecttypes/2"
    private val formulierId = UUID.fromString("4e40fb4c-a29a-4e48-944b-c34a1ff6c8f4")
    private val taakId = UUID.fromString("58fad5ab-dc2f-11ec-9075-f22a405ce707")
    private val definitie = FormDefinition(JsonNodeFactory.instance.objectNode())

    private val taakService = mock<TaakService>()
    private val formService = mock<ObjectsApiFormDefinitionService>()

    private val bosrand = TestTenants.tenant(TestTenants.BOSRAND, modules = mapOf("taak" to TaakConfiguratie("http://objecten.example/t", typeBosrand)))
    private val wijdeVeld = TestTenants.tenant(TestTenants.WIJDE_VELD, modules = mapOf("taak" to TaakConfiguratie("http://objecten.example/t", typeWijdeVeld)))
    private val zonderTaak = TestTenants.tenant(TestTenants.BOSRAND)

    private fun query(vararg tenants: nl.nlportal.core.tenancy.TenantDefinition) = TaakFormQuery(taakService, formService, TestTenants.directory(*tenants))

    private fun burger() = JwtBuilder().vertegenwoordigdeBsn("569312863").buildAuthentication()

    private suspend fun taakMetFormulier() {
        val taak = mock<TaakV2>()
        whenever(taak.portaalformulier).thenReturn(TaakForm(TaakFormulierV2("id", formulierId.toString())))
        whenever(taakService.getTaakByIdV2(any(), any())).thenReturn(taak)
    }

    @Test
    fun `elke tenant vraagt de formulierdefinitie op met het eigen objecttype`() {
        val query = query(bosrand, wijdeVeld)
        runTest {
            taakMetFormulier()
            whenever(formService.getObjectsApiFormDefinitionById(any(), any())).thenReturn(definitie)
        }

        runTest(ReactorContext(TestTenants.tenantContext(TestTenants.BOSRAND))) { query.getFormDefinitionByTaskId(taakId, burger()) }
        runTest(ReactorContext(TestTenants.tenantContext(TestTenants.WIJDE_VELD))) { query.getFormDefinitionByTaskId(taakId, burger()) }

        runTest {
            verify(formService).getObjectsApiFormDefinitionById(formulierId, typeBosrand)
            verify(formService).getObjectsApiFormDefinitionById(formulierId, typeWijdeVeld)
        }
    }

    @Test
    fun `een mismatch geeft een fout zonder object-ID of URL`() =
        runTest(ReactorContext(TestTenants.tenantContext(TestTenants.BOSRAND))) {
            taakMetFormulier()
            whenever(formService.getObjectsApiFormDefinitionById(any(), any())).thenThrow(FormDefinitionObjectTypeException())

            val fout = assertThrows<ResponseStatusException> { query(bosrand).getFormDefinitionByTaskId(taakId, burger()) }

            assertThat(fout.message).doesNotContain(formulierId.toString(), taakId.toString(), "http")
        }

    @Test
    fun `een tenant zonder modules taak faalt gesloten zonder de formulierdefinitie op te halen`() =
        runTest(ReactorContext(TestTenants.tenantContext(TestTenants.BOSRAND))) {
            taakMetFormulier()

            assertThrows<ModuleNotConfiguredException> { query(zonderTaak).getFormDefinitionByTaskId(taakId, burger()) }

            verify(formService, never()).getObjectsApiFormDefinitionById(any(), eq(typeBosrand))
        }
}