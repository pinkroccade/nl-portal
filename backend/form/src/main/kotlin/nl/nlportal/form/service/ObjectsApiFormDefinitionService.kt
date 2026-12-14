/*
 * Copyright 2015-2022 Den Haag, Ritense, the Netherlands.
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

import nl.nlportal.core.koppeling.NietGevondenException
import nl.nlportal.form.domain.ObjectsApiFormIoFormDefinition
import nl.nlportal.form.graphql.FormDefinition
import nl.nlportal.zgw.objectenapi.service.ObjectenApiService
import java.util.UUID

/**
 * Haalt een formulierdefinitie op uit de Objecten API van de tenant. De aanroeper geeft het objecttype dat deze tenant voor
 * formulierdefinities gebruikt; het opgehaalde object moet precies dat type hebben, anders wordt het niet teruggegeven.
 * Zo laat een taak geen willekeurig object als formulier renderen, ook niet als twee tenants dezelfde Objecten API delen.
 */
class ObjectsApiFormDefinitionService(
    private val objectenApiService: ObjectenApiService,
) {
    suspend fun getObjectsApiFormDefinitionById(
        objectId: UUID,
        verwachtObjectTypeUrl: String,
    ): FormDefinition {
        val obj = objectenApiService.getObjectById<ObjectsApiFormIoFormDefinition>(objectId.toString()) ?: throw NietGevondenException()
        controleerObjectType(obj.type, verwachtObjectTypeUrl)
        return FormDefinition(obj.record.data.formDefinition)
    }

    companion object {
        /** Faalt gesloten: ook een lege verwachting of een ontbrekend type is een mismatch. De melding bevat geen object-ID of URL. */
        fun controleerObjectType(
            werkelijk: String?,
            verwacht: String,
        ) {
            if (verwacht.isBlank() || werkelijk != verwacht) throw FormDefinitionObjectTypeException()
        }
    }
}

/** Het object is niet van het objecttype dat de tenant voor formulierdefinities heeft ingesteld. De vaste melding noemt geen object-ID of URL. */
class FormDefinitionObjectTypeException : RuntimeException("Het object is geen formulierdefinitie van het ingestelde objecttype")