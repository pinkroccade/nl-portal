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
package nl.nlportal.architecture.fixtures.authparamclean

import nl.nlportal.portal.authentication.domain.PortalAuthentication
import org.springframework.graphql.data.method.annotation.Argument
import org.springframework.graphql.data.method.annotation.BatchMapping
import org.springframework.graphql.data.method.annotation.MutationMapping
import org.springframework.graphql.data.method.annotation.QueryMapping
import org.springframework.graphql.data.method.annotation.SchemaMapping
import org.springframework.graphql.data.method.annotation.SubscriptionMapping
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** Schone fixture: de root-handlers en de geneste velden met een client-argument ontvangen de identiteit; alleen de publieke REST-handlers niet. */
@Controller
class SchoneRootHandlers {
    @QueryMapping
    fun zaken(
        @Argument pagina: Int,
        authentication: PortalAuthentication,
    ): List<String> = emptyList()

    @MutationMapping
    fun zaakAfhandelen(
        @Argument id: String,
        authentication: PortalAuthentication,
    ): String = id

    @SubscriptionMapping
    fun zaakStatussen(authentication: PortalAuthentication): Int = 0
}

@RestController
@RequestMapping("/api/zaken")
class SchoneZaakRestController {
    @GetMapping("/{id}")
    fun zaak(
        id: String,
        authentication: PortalAuthentication,
    ): String = id
}

@Controller
class SchoneGenesteVelden {
    @SchemaMapping(typeName = "Zaak", field = "documenten")
    fun documenten(
        zaak: String,
        @Argument id: String?,
        authentication: PortalAuthentication,
    ): String = zaak

    @BatchMapping(typeName = "Zaak", field = "statussen")
    fun statussen(
        zaken: List<String>,
        @Argument id: String?,
        authentication: PortalAuthentication,
    ): List<String> = zaken

    /** Een genest veld zonder identiteit en zonder client-argument. */
    @SchemaMapping(typeName = "Zaak", field = "type")
    fun type(zaak: String): String = zaak
}

/** Publieke REST-handlers: het pad op de methode, precies `/api/public`, en het pad op de klasse. */
@RestController
class PubliekeRestController {
    @GetMapping("/api/public/ping")
    fun ping(): String = "pong"

    @GetMapping("/api/public")
    fun root(): String = "publiek"
}

@RestController
@RequestMapping("/api/public")
class SessieRestController {
    @GetMapping("/sessie")
    fun sessie(): String = "sessie"
}