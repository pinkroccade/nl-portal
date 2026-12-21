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
package nl.nlportal.documentenapi.configuratie

import nl.nlportal.core.tenancy.ModuleContext
import nl.nlportal.core.tenancy.ModuleOvertreding
import nl.nlportal.core.tenancy.NietErfbaar
import nl.nlportal.core.tenancy.TenantModuleConfiguratie
import nl.nlportal.documentenapi.domain.DocumentStatus
import nl.nlportal.documentenapi.domain.Vertrouwelijkheid
import java.net.URI

/**
 * De gegevens van de Documenten API voor een tenant, in het tenantbestand onder `modules.documenten-api`. De verbinding met elke
 * documenten-API (URL, authenticatie) staat als koppeling onder `koppelingen`; de sleutel van [documentApis] is de naam van die koppeling.
 */
data class DocumentenApiConfiguratie(
    /** De koppeling waar een upload naartoe gaat als de aanroeper er geen kiest. */
    @NietErfbaar val standaardDocumentApi: String,
    /** De documenten-API's van de tenant per naam; elke naam is ook de naam van een koppeling onder `koppelingen` met de URL en authenticatie. */
    @NietErfbaar val documentApis: Map<String, DocumentApiConfiguratie>,
    /**
     * De mimetypes die een upload mag hebben. Weglaten geeft [STANDAARD_MIME_TYPES]; een lege lijst wordt bij het opstarten geweigerd
     * (niets toegestaan is een vergissing, geen bedoelde instelling).
     */
    val toegestaneMimeTypes: Set<String> = STANDAARD_MIME_TYPES,
    /** De grootste upload in bytes; weglaten geeft [STANDAARD_MAXIMALE_UPLOADGROOTTE_BYTES]. */
    val maximaleUploadgrootteBytes: Long = STANDAARD_MAXIMALE_UPLOADGROOTTE_BYTES,
    /**
     * De auteur van een geüpload document, voor alle uploads van de tenant gelijk; weglaten geeft [STANDAARD_AUTEUR]. Het is vrije metadata die
     * medewerkers in het zaaksysteem zien, dus nooit een identificatie van de inwoner. Hoogstens [MAXIMALE_AUTEURLENGTE] tekens (Documenten-API).
     */
    val auteur: String = STANDAARD_AUTEUR,
    /**
     * De vertrouwelijkheidsaanduidingen waarvan een document zichtbaar is voor de inwoner; een document met een andere aanduiding valt weg uit lijsten
     * en downloads. Weglaten geeft openbaar, beperkt openbaar, intern en zaakvertrouwelijk.
     */
    val vertrouwelijkheidsaanduidingWitlijst: List<Vertrouwelijkheid> =
        listOf(
            Vertrouwelijkheid.OPENBAAR,
            Vertrouwelijkheid.BEPERKT_OPENBAAR,
            Vertrouwelijkheid.INTERN,
            Vertrouwelijkheid.ZAAKVERTROUWELIJK,
        ),
    /** De documentstatussen waarvan een document zichtbaar is voor de inwoner; weglaten geeft definitief en gearchiveerd. */
    val statusWitlijst: List<DocumentStatus> = listOf(DocumentStatus.DEFINITIEF, DocumentStatus.GEARCHIVEERD),
) {
    companion object {
        const val STANDAARD_AUTEUR = "Aanvrager via NL Portal"

        /** De maximale lengte van `auteur` in de Documenten-API. */
        const val MAXIMALE_AUTEURLENGTE = 200

        /** 10 MiB: ruim genoeg voor een gescande bijlage, ver onder wat een inwoner nodig heeft om het geheugen van een pod te vullen. */
        const val STANDAARD_MAXIMALE_UPLOADGROOTTE_BYTES: Long = 10L * 1024 * 1024

        /** Veilige standaard: documenten en afbeeldingen die een inwoner bij een taak meestuurt, geen uitvoerbare bestanden of archieven. */
        val STANDAARD_MIME_TYPES: Set<String> =
            setOf(
                "application/pdf",
                "image/png",
                "image/jpeg",
                "text/plain",
                "application/msword",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.ms-excel",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            )
    }
}

/** De gegevens bij één documenten-API voor uploads; de koppeling met dezelfde naam bepaalt waar de API staat. */
data class DocumentApiConfiguratie(
    /** Het RSIN van de organisatie die als bronorganisatie op een geüpload document komt; zonder RSIN is uploaden naar deze API niet mogelijk. */
    @NietErfbaar val rsin: String? = null,
    /** De URL van het informatieobjecttype voor een upload als de aanroeper er geen opgeeft; zonder type is uploaden zonder keuze niet mogelijk. */
    @NietErfbaar val documentTypeUrl: String? = null,
)

/** Draagt [DocumentenApiConfiguratie] bij aan het tenantbestand (T5-haakpunt) en bewaakt dat elke document-API een koppeling heeft. */
class DocumentenApiTenantConfiguratie : TenantModuleConfiguratie<DocumentenApiConfiguratie> {
    override val naam = NAAM
    override val klasse = DocumentenApiConfiguratie::class

    override fun valideer(
        configuratie: DocumentenApiConfiguratie,
        context: ModuleContext,
    ): List<ModuleOvertreding> =
        buildList {
            if (configuratie.documentApis.isEmpty()) add(ModuleOvertreding("documentApis", "minstens een document-API"))
            if (configuratie.standaardDocumentApi !in configuratie.documentApis) {
                add(ModuleOvertreding("standaardDocumentApi", "moet een van de sleutels van documentApis zijn"))
            }
            if (configuratie.toegestaneMimeTypes.isEmpty()) {
                add(ModuleOvertreding("toegestaneMimeTypes", "minstens een mimetype, of weglaten voor de standaardlijst"))
            }
            if (configuratie.maximaleUploadgrootteBytes <= 0) add(ModuleOvertreding("maximaleUploadgrootteBytes", "moet groter zijn dan nul"))
            if (configuratie.auteur.isBlank() || configuratie.auteur.length > DocumentenApiConfiguratie.MAXIMALE_AUTEURLENGTE) {
                add(ModuleOvertreding("auteur", "niet leeg en hoogstens ${DocumentenApiConfiguratie.MAXIMALE_AUTEURLENGTE} tekens, of weglaten voor de standaardauteur"))
            }
            configuratie.documentApis.keys.filter { it !in context.koppelingen }.forEach {
                add(ModuleOvertreding("documentApis.$it", "er is geen koppeling met deze naam onder koppelingen"))
            }
            addAll(overlappendeBasisUrls(configuratie, context))
        }

    /** Twee document-API's mogen niet op dezelfde basis-URL of een prefix op segmentgrens van elkaar staan: een document-URL valt dan onder allebei. */
    private fun overlappendeBasisUrls(
        configuratie: DocumentenApiConfiguratie,
        context: ModuleContext,
    ): List<ModuleOvertreding> {
        val basis = configuratie.documentApis.keys.mapNotNull { naam -> context.koppelingUrls[naam]?.let { naam to segmenten(it) } }
        return basis
            .filter { (naam, eigen) -> basis.any { (ander, andere) -> ander != naam && eigen.size >= andere.size && eigen.take(andere.size) == andere } }
            .map { (naam, _) -> ModuleOvertreding("documentApis.$naam", "de basis-URL van de koppeling valt samen met of binnen die van een andere document-API") }
    }

    /** Schema, host, poort (standaardpoort weggelaten) en pad per segment; een niet te lezen URL geeft een eigen, nooit overlappende lijst. */
    private fun segmenten(url: String): List<String> {
        val uri = runCatching { URI(url) }.getOrNull() ?: return listOf("ongeldig:$url")
        val schema = uri.scheme?.lowercase().orEmpty()
        val poort = uri.port.takeUnless { it == -1 || (schema == "https" && it == 443) || (schema == "http" && it == 80) }
        return listOf(schema, uri.host?.lowercase().orEmpty(), poort?.toString().orEmpty()) +
            uri.path
                .orEmpty()
                .split('/')
                .filter { it.isNotEmpty() }
    }

    companion object {
        /** De sleutel onder `modules`, ook de modulenaam bij het opvragen van een koppeling. */
        const val NAAM = "documenten-api"
    }
}