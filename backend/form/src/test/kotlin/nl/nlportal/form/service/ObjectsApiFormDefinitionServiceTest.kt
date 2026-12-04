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
package nl.nlportal.form.service

import nl.nlportal.form.service.ObjectsApiFormDefinitionService.Companion.controleerObjectType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ObjectsApiFormDefinitionServiceTest {
    private val typeBosrand = "http://objecten.bosrand.example/api/v2/objecttypes/4b5f4fba-0746-11ed-b939-0242ac120002"
    private val typeWijdeVeld = "http://objecten.wijdeveld.example/api/v2/objecttypes/9c1d0a52-0746-11ed-b939-0242ac120002"

    @Test
    fun `een object van het verwachte type wordt geaccepteerd`() {
        controleerObjectType(typeBosrand, typeBosrand)
    }

    @Test
    fun `twee tenants met een verschillend objecttype accepteren elk alleen het eigen type`() {
        controleerObjectType(typeBosrand, verwacht = typeBosrand)
        controleerObjectType(typeWijdeVeld, verwacht = typeWijdeVeld)

        assertThrows<FormDefinitionObjectTypeException> { controleerObjectType(typeWijdeVeld, verwacht = typeBosrand) }
        assertThrows<FormDefinitionObjectTypeException> { controleerObjectType(typeBosrand, verwacht = typeWijdeVeld) }
    }

    @Test
    fun `een mismatch geeft een fout zonder URL of ID in de melding`() {
        val fout = assertThrows<FormDefinitionObjectTypeException> { controleerObjectType(typeWijdeVeld, verwacht = typeBosrand) }

        assertThat(fout.message).doesNotContain("objecten.", "4b5f4fba", "9c1d0a52", "http")
    }

    @Test
    fun `een lege verwachting of een ontbrekend type faalt gesloten in plaats van de controle over te slaan`() {
        assertThrows<FormDefinitionObjectTypeException> { controleerObjectType(typeBosrand, verwacht = "") }
        assertThrows<FormDefinitionObjectTypeException> { controleerObjectType(typeBosrand, verwacht = "  ") }
        assertThrows<FormDefinitionObjectTypeException> { controleerObjectType(null, verwacht = typeBosrand) }
    }
}