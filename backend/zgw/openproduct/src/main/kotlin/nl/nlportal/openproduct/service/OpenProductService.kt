/*
 * Copyright 2015-2025 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.openproduct.service

import io.github.oshai.kotlinlogging.KotlinLogging
import java.util.UUID
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.domain.Vertegenwoordigde
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.lijstZonderMislukteBronnen
import nl.nlportal.core.koppeling.nietGevondenAlsNull
import nl.nlportal.core.util.ZgwUrls
import nl.nlportal.core.util.ZgwUrls.extractId
import nl.nlportal.core.util.uitBron
import nl.nlportal.documentenapi.domain.Document
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.openproduct.client.OpenProductClient
import nl.nlportal.openproduct.client.OpenProductTypeClient
import nl.nlportal.openproduct.client.domain.OpenProductActie
import nl.nlportal.openproduct.client.domain.OpenProductActiesFilters
import nl.nlportal.openproduct.client.domain.OpenProductBestand
import nl.nlportal.openproduct.client.domain.OpenProductBestandenFilters
import nl.nlportal.openproduct.client.domain.OpenProductContact
import nl.nlportal.openproduct.client.domain.OpenProductContactenFilters
import nl.nlportal.openproduct.client.domain.OpenProductContentElement
import nl.nlportal.openproduct.client.domain.OpenProductLink
import nl.nlportal.openproduct.client.domain.OpenProductLinksFilters
import nl.nlportal.openproduct.client.domain.OpenProductLocatie
import nl.nlportal.openproduct.client.domain.OpenProductLocatiesFilters
import nl.nlportal.openproduct.client.domain.OpenProductOrganisatie
import nl.nlportal.openproduct.client.domain.OpenProductOrganisatiesFilters
import nl.nlportal.openproduct.client.domain.OpenProductPrijs
import nl.nlportal.openproduct.client.domain.OpenProductPrijzenFilters
import nl.nlportal.openproduct.client.domain.OpenProductProduct
import nl.nlportal.openproduct.client.domain.OpenProductProductType
import nl.nlportal.openproduct.client.domain.OpenProductProductTypesFilters
import nl.nlportal.openproduct.client.domain.OpenProductProductUpdate
import nl.nlportal.openproduct.client.domain.OpenProductProductenFilters
import nl.nlportal.openproduct.client.domain.OpenProductSchema
import nl.nlportal.openproduct.client.domain.OpenProductSchemasFilters
import nl.nlportal.openproduct.client.domain.OpenProductThema
import nl.nlportal.openproduct.client.domain.OpenProductThemasFilters
import nl.nlportal.openproduct.client.domain.OpenProductToegestaneStatus
import nl.nlportal.openproduct.client.domain.OpenProductUrl
import nl.nlportal.core.koppeling.ResultPage
import nl.nlportal.openproduct.client.path.Acties
import nl.nlportal.openproduct.client.path.Bestanden
import nl.nlportal.openproduct.client.path.Contacten
import nl.nlportal.openproduct.client.path.Links
import nl.nlportal.openproduct.client.path.Locaties
import nl.nlportal.openproduct.client.path.Organisaties
import nl.nlportal.openproduct.client.path.Prijzen
import nl.nlportal.openproduct.client.path.ProductTypes
import nl.nlportal.openproduct.client.path.Producten
import nl.nlportal.openproduct.client.path.Schemas
import nl.nlportal.openproduct.client.path.Themas
import nl.nlportal.openproduct.graphql.domain.OpenProductThemaHierarchy
import nl.nlportal.zakenapi.domain.Zaak
import nl.nlportal.zakenapi.service.ZaakBronnen
import nl.nlportal.zakenapi.service.ZaakVraag
import nl.nlportal.zgw.objectenapi.client.ObjectsApiClient
import nl.nlportal.zgw.objectenapi.domain.Comparator
import nl.nlportal.zgw.objectenapi.domain.ObjectSearchParameter
import nl.nlportal.zgw.objectenapi.domain.ObjectsApiObject
import nl.nlportal.zgw.taak.domain.TaakObjectV2
import nl.nlportal.zgw.taak.domain.TaakV2
import nl.nlportal.zgw.taak.graphql.TaakPageV2
import nl.nlportal.zgw.taak.service.TaakService

@Suppress("UNCHECKED_CAST")
class OpenProductService(
    private val openProductClient: OpenProductClient,
    private val openProductTypeClient: OpenProductTypeClient,
    private val zaakBronnen: ZaakBronnen,
    private val machtigingsbereik: Machtigingsbereik,
    private val documentenApiService: DocumentenApiService,
    private val taakService: TaakService,
) {
    /**
     * Get published themas
     * @param: pageNumber, number for pagination
     * @param: pageSize, size for pagination
     * @param: extraSearchVariables, extra search variables to extend the search
     * @return: Result of themas
     */
    suspend fun getThemas(
        authentication: PortalAuthentication,
        pageNumber: Int,
        pageSize: Int,
        extraSearchVariables: List<Pair<OpenProductThemasFilters, Any>> = emptyList(),
    ): ResultPage<OpenProductThema> {
        val searchVariables =
            themasZoekvariabelen(authentication, pageNumber, pageSize, extraSearchVariables)
                ?: return ResultPage(count = 0, results = emptyList())
        return openProductTypeClient.path<Themas>().get(searchVariables)
    }

    /** Alle gepubliceerde thema's binnen het machtigingsbereik, alle pagina's (#1200); een afkap is een KoppelingException, nooit een kortere lijst. */
    private suspend fun alleThemas(authentication: PortalAuthentication): List<OpenProductThema> {
        val searchVariables = themasZoekvariabelen(authentication, 1, VOLLEDIGE_LIJST_PAGINAGROOTTE, emptyList()) ?: return emptyList()
        return openProductTypeClient.path<Themas>().getAll(searchVariables)
    }

    /** De zoekvariabelen voor thema's; `null` als het machtigingsbereik leeg is (niets toegestaan). */
    private suspend fun themasZoekvariabelen(
        authentication: PortalAuthentication,
        pageNumber: Int,
        pageSize: Int,
        extraSearchVariables: List<Pair<OpenProductThemasFilters, Any>>,
    ): List<Pair<OpenProductThemasFilters, Any>>? {
        val searchVariables =
            mutableListOf<Pair<OpenProductThemasFilters, Any>>(
                OpenProductThemasFilters.PAGE to pageNumber.toString(),
                OpenProductThemasFilters.PAGE_SIZE to pageSize.toString(),
                OpenProductThemasFilters.GEPUBLICEERD to true,
            )

        if (extraSearchVariables.isNotEmpty()) {
            searchVariables.addAll(extraSearchVariables)
        }

        machtigingsbereik.voor(authentication).producttypen?.let {
            // Een leeg bereik staat niets toe; zonder deze toets zou het filter wegvallen en alles zichtbaar worden.
            if (it.isEmpty()) return null
            searchVariables.add(OpenProductThemasFilters.PRODUCTTYPEN_UUID_IN to it.joinToString(","))
        }
        return searchVariables
    }

    /**
     * Get only published hoofd themas
     * @return: List of hoofd themas
     */
    suspend fun getHoofdThemas(
        authentication: PortalAuthentication,
    ): List<OpenProductThema> = alleThemas(authentication).filter { it.hoofdThema == null }

    /**
     * Get published hoofd themas based of the products of the authenticated user
     * @param: authentication, authenticated user
     * @return: List of themas
     */
    suspend fun getHoofdThemasByProducten(
        authentication: PortalAuthentication,
    ): List<OpenProductThema> {
        val producten =
            alleProducten(authentication)

        if (producten.isEmpty()) {
            return emptyList()
        }

        val hoofdThemas = mutableSetOf<OpenProductThema>()
        val themas =
            alleThemas(authentication)

        // loop through producten to get via the producttypen the hoofdthemas
        producten.forEach { product ->
            themas
                .filter { thema ->
                    thema.producttypen.any { productType ->
                        productType.uuid == product.producttype.uuid
                    }
                }.forEach { thema ->
                    collectThemaHierarchyUpFromSubThema(
                        themaId = thema.uuid,
                        themas = themas,
                    ).filter { collectThemaHierarchyUpFromSubThema -> collectThemaHierarchyUpFromSubThema.hoofdThema == null }
                        .let { hoofdThemaList ->
                            hoofdThemas.addAll(hoofdThemaList)
                        }
                }
        }

        return hoofdThemas.toList()
    }

    /**
     * Get hierarchy of all published themas
     * @return: List of thema hierarchy
     */
    suspend fun getThemasHierarchy(
        authentication: PortalAuthentication,
    ): List<OpenProductThemaHierarchy> {
        val themasHierarchy = mutableListOf<OpenProductThemaHierarchy>()
        val themas =
            alleThemas(authentication)
        val hoofdThemas = themas.filter { it.hoofdThema == null }

        hoofdThemas.forEach {
            themasHierarchy.add(
                searchSubThemasHierarchy(
                    thema = it,
                    themas = themas,
                ),
            )
        }

        return themasHierarchy
    }

    /**
     * Get thema
     * @param: id, uuid of the thema
     * @return: thema of null (an upstream not-found becomes null; every other failure propagates)
     */
    suspend fun getThema(
        authentication: PortalAuthentication,
        id: UUID,
    ): OpenProductThema? {
        val thema =
            nietGevondenAlsNull {
                openProductTypeClient.path<Themas>().get(id = id)
            } ?: return null

        if (!machtigingsbereik.voor(authentication).staatEenVanDeProducttypenToe(thema.producttypen.map { it.uuid })) {
            throw GeenToegangException()
        }

        return thema
    }

    /**
     * Get thema hierarchy only for the requested thema
     * @param: id, uuid of thema
     * @return: List of thema hierarchy
     */
    suspend fun getThemaHierarchy(
        authentication: PortalAuthentication,
        id: UUID,
    ): List<OpenProductThemaHierarchy> {
        val thema =
            nietGevondenAlsNull {
                openProductTypeClient.path<Themas>().get(id = id)
            } ?: return emptyList()

        return buildThemaHierachy(
            authentication = authentication,
            thema = thema,
        )
    }

    /**
     * Get productTypes
     * @param: pageNumber, number for pagination
     * @param: pageSize, size for pagination
     * @param: language, language of the producttype, default is NL
     * @param: extraSearchVariables, extra search variables to extend the search
     * @return: Result of productTypes
     */
    suspend fun getProductTypes(
        pageNumber: Int,
        pageSize: Int,
        language: String? = null,
        extraSearchVariables: List<Pair<OpenProductProductTypesFilters, Any>> = emptyList(),
    ): ResultPage<OpenProductProductType> {
        val searchVariables =
            mutableListOf<Pair<OpenProductProductTypesFilters, Any>>(
                OpenProductProductTypesFilters.PAGE to pageNumber.toString(),
                OpenProductProductTypesFilters.PAGE_SIZE to pageSize.toString(),
                OpenProductProductTypesFilters.GEPUBLICEERD to true,
            )

        if (extraSearchVariables.isNotEmpty()) {
            searchVariables.addAll(extraSearchVariables)
        }
        return openProductTypeClient.path<ProductTypes>().get(
            searchFilters = searchVariables,
            language = language,
        )
    }

    /**
     * Get producttype
     * @param: id, uuid of the producttype
     * @param: language, language of productype, is optional
     * @return: Producttype or null (an upstream not-found becomes null; every other failure propagates)
     */
    suspend fun getProductType(
        id: UUID,
        language: String? = null,
    ): OpenProductProductType? =
        nietGevondenAlsNull {
            openProductTypeClient.path<ProductTypes>().get(
                id = id,
                language = language,
            )
        }

    /**
     * Get acties
     * @param: pageNumber, number for pagination
     * @param: pageSize, size for pagination
     * @param: extraSearchVariables, extra search variables to extend the search
     * @return: Result of acties
     */
    suspend fun getActies(
        pageNumber: Int,
        pageSize: Int,
        extraSearchVariables: List<Pair<OpenProductActiesFilters, Any>> = emptyList(),
    ): ResultPage<OpenProductActie> {
        val searchVariables =
            mutableListOf<Pair<OpenProductActiesFilters, Any>>(
                OpenProductActiesFilters.PAGE to pageNumber.toString(),
                OpenProductActiesFilters.PAGE_SIZE to pageSize.toString(),
            )

        if (extraSearchVariables.isNotEmpty()) {
            searchVariables.addAll(extraSearchVariables)
        }
        return openProductTypeClient.path<Acties>().get(searchVariables)
    }

    /**
     * Get actie
     * @param: id, uuid of actie
     * @return: actie or null (an upstream not-found becomes null; every other failure propagates)
     */
    suspend fun getActie(id: UUID): OpenProductActie? =
        nietGevondenAlsNull {
            openProductTypeClient.path<Acties>().get(id = id)
        }

    /**
     * Get bestanden
     * @param: pageNumber, number for pagination
     * @param: pageSize, size for pagination
     * @param: naam, naam of bestand, is optional
     * @param: extraSearchVariables, extra search variables to extend the search
     * @return: Result of bestanden
     */
    suspend fun getBestanden(
        pageNumber: Int,
        pageSize: Int,
        naam: String? = null,
        extraSearchVariables: List<Pair<OpenProductBestandenFilters, Any>> = emptyList(),
    ): ResultPage<OpenProductBestand> {
        val searchVariables =
            mutableListOf<Pair<OpenProductBestandenFilters, Any>>(
                OpenProductBestandenFilters.PAGE to pageNumber.toString(),
                OpenProductBestandenFilters.PAGE_SIZE to pageSize.toString(),
            )

        naam?.let {
            searchVariables.add(OpenProductBestandenFilters.NAAM_CONTAINS to it)
        }

        if (extraSearchVariables.isNotEmpty()) {
            searchVariables.addAll(extraSearchVariables)
        }
        return openProductTypeClient.path<Bestanden>().get(searchVariables)
    }

    /**
     * Get bestand
     * @param: id, uuid of bestand
     * @return: bestand or null (an upstream not-found becomes null; every other failure propagates)
     */
    suspend fun getBestand(id: UUID): OpenProductBestand? =
        nietGevondenAlsNull {
            openProductTypeClient.path<Bestanden>().get(id = id)
        }

    /**
     * Get conatcten
     * @param: pageNumber, number for pagination
     * @param: pageSize, size for pagination
     * @param: naam, naam of contact, is optional
     * @param: extraSearchVariables, extra search variables to extend the search
     * @return: Result of contacten
     */
    suspend fun getContacten(
        pageNumber: Int,
        pageSize: Int,
        naam: String? = null,
        extraSearchVariables: List<Pair<OpenProductContactenFilters, Any>> = emptyList(),
    ): ResultPage<OpenProductContact> {
        val searchVariables =
            mutableListOf<Pair<OpenProductContactenFilters, Any>>(
                OpenProductContactenFilters.PAGE to pageNumber.toString(),
                OpenProductContactenFilters.PAGE_SIZE to pageSize.toString(),
            )

        naam?.let {
            searchVariables.add(OpenProductContactenFilters.NAAM to it)
        }

        if (extraSearchVariables.isNotEmpty()) {
            searchVariables.addAll(extraSearchVariables)
        }
        return openProductTypeClient.path<Contacten>().get(searchVariables)
    }

    /**
     * Get contact
     * @param: id, uuid of contact
     * @return: contact or null (an upstream not-found becomes null; every other failure propagates)
     */
    suspend fun getContact(id: UUID): OpenProductContact? =
        nietGevondenAlsNull {
            openProductTypeClient.path<Contacten>().get(id = id)
        }

    /**
     * Get locaties
     * @param: pageNumber, number for pagination
     * @param: pageSize, size for pagination
     * @param: naam, naam of locatie, is optional
     * @param: extraSearchVariables, extra search variables to extend the search
     * @return: Result of locaties
     */
    suspend fun getLocaties(
        pageNumber: Int,
        pageSize: Int,
        naam: String? = null,
        extraSearchVariables: List<Pair<OpenProductLocatiesFilters, Any>> = emptyList(),
    ): ResultPage<OpenProductLocatie> {
        val searchVariables =
            mutableListOf<Pair<OpenProductLocatiesFilters, Any>>(
                OpenProductLocatiesFilters.PAGE to pageNumber.toString(),
                OpenProductLocatiesFilters.PAGE_SIZE to pageSize.toString(),
            )

        naam?.let {
            searchVariables.add(OpenProductLocatiesFilters.NAAM_EXACT to it)
        }
        if (extraSearchVariables.isNotEmpty()) {
            searchVariables.addAll(extraSearchVariables)
        }
        return openProductTypeClient.path<Locaties>().get(searchVariables)
    }

    /**
     * Get locatie
     * @param: id, uuid of locatie
     * @return: locatie or null (an upstream not-found becomes null; every other failure propagates)
     */
    suspend fun getLocatie(id: UUID): OpenProductLocatie? =
        nietGevondenAlsNull {
            openProductTypeClient.path<Locaties>().get(id = id)
        }

    /**
     * Get organisaties
     * @param: pageNumber, number for pagination
     * @param: pageSize, size for pagination
     * @param: naam, naam of organisatie, is optional
     * @param: extraSearchVariables, extra search variables to extend the search
     * @return: Result of organisaties
     */
    suspend fun getOrganisaties(
        pageNumber: Int,
        pageSize: Int,
        naam: String? = null,
        extraSearchVariables: List<Pair<OpenProductOrganisatiesFilters, Any>> = emptyList(),
    ): ResultPage<OpenProductOrganisatie> {
        val searchVariables =
            mutableListOf<Pair<OpenProductOrganisatiesFilters, Any>>(
                OpenProductOrganisatiesFilters.PAGE to pageNumber.toString(),
                OpenProductOrganisatiesFilters.PAGE_SIZE to pageSize.toString(),
            )

        naam?.let {
            searchVariables.add(OpenProductOrganisatiesFilters.NAAM_EXACT to it)
        }
        if (extraSearchVariables.isNotEmpty()) {
            searchVariables.addAll(extraSearchVariables)
        }
        return openProductTypeClient.path<Organisaties>().get(searchVariables)
    }

    /**
     * Get organisatie
     * @param: id, uuid of organisatie
     * @return: organisatie or null (an upstream not-found becomes null; every other failure propagates)
     */
    suspend fun getOrganisatie(id: UUID): OpenProductOrganisatie? =
        nietGevondenAlsNull {
            openProductTypeClient.path<Organisaties>().get(id = id)
        }

    /**
     * Get prijzen
     * @param: pageNumber, number for pagination
     * @param: pageSize, size for pagination
     * @param: extraSearchVariables, extra search variables to extend the search
     * @return: Result of prijzen
     */
    suspend fun getPrijzen(
        pageNumber: Int,
        pageSize: Int,
        extraSearchVariables: List<Pair<OpenProductPrijzenFilters, Any>> = emptyList(),
    ): ResultPage<OpenProductPrijs> {
        val searchVariables =
            mutableListOf<Pair<OpenProductPrijzenFilters, Any>>(
                OpenProductPrijzenFilters.PAGE to pageNumber.toString(),
                OpenProductPrijzenFilters.PAGE_SIZE to pageSize.toString(),
            )
        if (extraSearchVariables.isNotEmpty()) {
            searchVariables.addAll(extraSearchVariables)
        }
        return openProductTypeClient.path<Prijzen>().get(searchVariables)
    }

    /**
     * Get prijs
     * @param: id, uuid if prijs
     * @return: prijs or null (an upstream not-found becomes null; every other failure propagates)
     */
    suspend fun getPrijs(id: UUID): OpenProductPrijs? =
        nietGevondenAlsNull {
            openProductTypeClient.path<Prijzen>().get(id = id)
        }

    /**
     * Get schemas
     * @param: pageNumber, number for pagination
     * @param: pageSize, size for pagination
     * @param: extraSearchVariables, extra search variables to extend the search
     * @return: Result of schemas
     */
    suspend fun getSchemas(
        pageNumber: Int,
        pageSize: Int,
        extraSearchVariables: List<Pair<OpenProductSchemasFilters, Any>> = emptyList(),
    ): ResultPage<OpenProductSchema> {
        val searchVariables =
            mutableListOf<Pair<OpenProductSchemasFilters, Any>>(
                OpenProductSchemasFilters.PAGE to pageNumber.toString(),
                OpenProductSchemasFilters.PAGE_SIZE to pageSize.toString(),
            )
        if (extraSearchVariables.isNotEmpty()) {
            searchVariables.addAll(extraSearchVariables)
        }
        return openProductTypeClient.path<Schemas>().get(searchVariables)
    }

    /**
     * Get schema
     * @param: id, uuid of schema
     * @return: schema or null (an upstream not-found becomes null; every other failure propagates)
     */
    suspend fun getSchema(id: UUID): OpenProductSchema? =
        nietGevondenAlsNull {
            openProductTypeClient.path<Schemas>().get(id = id)
        }

    /**
     * Get links
     * @param: pageNumber, number for pagination
     * @param: pageSize, size for pagination
     * @param: extraSearchVariables, extra search variables to extend the search
     * @return: Result of links
     */
    suspend fun getLinks(
        pageNumber: Int,
        pageSize: Int,
        extraSearchVariables: List<Pair<OpenProductLinksFilters, Any>> = emptyList(),
    ): ResultPage<OpenProductLink> {
        val searchVariables =
            mutableListOf<Pair<OpenProductLinksFilters, Any>>(
                OpenProductLinksFilters.PAGE to pageNumber.toString(),
                OpenProductLinksFilters.PAGE_SIZE to pageSize.toString(),
            )
        if (extraSearchVariables.isNotEmpty()) {
            searchVariables.addAll(extraSearchVariables)
        }
        return openProductTypeClient.path<Links>().get(searchVariables)
    }

    /**
     * Get link
     * @param: id, uuid of link
     * @return: link or null (an upstream not-found becomes null; every other failure propagates)
     */
    suspend fun getLink(id: UUID): OpenProductLink? =
        nietGevondenAlsNull {
            openProductTypeClient.path<Links>().get(id = id)
        }

    /**
     * Get content of producttype
     * @param: productTypeId, producttype id
     * @return: List of producttype content (an upstream not-found becomes null; every other failure propagates)
     */
    suspend fun getProductTypeContent(productTypeId: UUID): List<OpenProductContentElement>? =
        nietGevondenAlsNull {
            openProductTypeClient.path<ProductTypes>().get(id = productTypeId)
        }

    /**
     * Get producten
     * @param: pageNumber, number for pagination
     * @param: pageSize, size for pagination
     * @param: extraSearchVariables, extra search variables to extend the search
     * @param: status, status of product
     * @param: productTypeCode, producttype code
     * @param: productTypeId, producttype uuid
     * @return: Result of producten
     */
    suspend fun getProducten(
        authentication: PortalAuthentication,
        pageNumber: Int,
        pageSize: Int,
        extraSearchVariables: List<Pair<OpenProductProductenFilters, String>> = emptyList(),
        status: OpenProductToegestaneStatus? = null,
        productTypeCode: String? = null,
        productTypeId: String? = null,
        productTypeCodes: List<String>? = null,
        productTypeIds: List<UUID>? = null,
    ): ResultPage<OpenProductProduct> {
        val searchVariables =
            productenZoekvariabelen(
                authentication,
                pageNumber,
                pageSize,
                extraSearchVariables,
                status,
                productTypeCode,
                productTypeId,
                productTypeCodes,
                productTypeIds,
            ) ?: return ResultPage(count = 0, results = emptyList())
        return openProductClient.path<Producten>().get(
            searchFilters = searchVariables,
        )
    }

    /** Alle gepubliceerde producten van de gebruiker binnen het machtigingsbereik, alle pagina's (#1200); een afkap is een KoppelingException. */
    private suspend fun alleProducten(
        authentication: PortalAuthentication,
        extraSearchVariables: List<Pair<OpenProductProductenFilters, String>> = emptyList(),
    ): List<OpenProductProduct> {
        val searchVariables =
            productenZoekvariabelen(authentication, 1, VOLLEDIGE_LIJST_PAGINAGROOTTE, extraSearchVariables, null, null, null, null, null)
                ?: return emptyList()
        return openProductClient.path<Producten>().getAll(searchVariables)
    }

    /** De zoekvariabelen voor producten; `null` als het machtigingsbereik niets toestaat. */
    @Suppress("LongParameterList")
    private suspend fun productenZoekvariabelen(
        authentication: PortalAuthentication,
        pageNumber: Int,
        pageSize: Int,
        extraSearchVariables: List<Pair<OpenProductProductenFilters, String>>,
        status: OpenProductToegestaneStatus?,
        productTypeCode: String?,
        productTypeId: String?,
        productTypeCodes: List<String>?,
        productTypeIds: List<UUID>?,
    ): List<Pair<OpenProductProductenFilters, Any>>? {
        val searchVariables =
            mutableListOf<Pair<OpenProductProductenFilters, Any>>(
                OpenProductProductenFilters.PAGE to pageNumber.toString(),
                OpenProductProductenFilters.PAGE_SIZE to pageSize.toString(),
                OpenProductProductenFilters.GEPUBLICEERD to true,
            )

        searchVariables.addAll(getEigenaarFilter(authentication))

        if (extraSearchVariables.isNotEmpty()) {
            searchVariables.addAll(extraSearchVariables)
        }

        status?.let {
            searchVariables.add(OpenProductProductenFilters.STATUS to it.toString().lowercase())
        }

        productTypeCode?.let {
            searchVariables.add(OpenProductProductenFilters.PRODUCTTYPE_CODE to it)
        }

        productTypeCodes?.let {
            searchVariables.add(OpenProductProductenFilters.PRODUCTTYPE_CODE_IN to it.joinToString(","))
        }

        productTypeId?.let {
            searchVariables.add(OpenProductProductenFilters.PRODUCTTYPE_UUID to it)
        }

        val bereik = machtigingsbereik.voor(authentication)
        val gevraagd = productTypeIds.orEmpty()
        val beperkt = bereik.producttypen
        val allowedProductTypes =
            when {
                beperkt == null -> gevraagd
                gevraagd.isEmpty() -> beperkt.toList()
                else -> bereik.filterProducttypen(gevraagd)
            }

        // Niets toegestaan: zonder deze toets zou het filter wegvallen en alles zichtbaar worden.
        if (beperkt != null && allowedProductTypes.isEmpty()) return null

        if (allowedProductTypes.isNotEmpty()) {
            searchVariables.add(OpenProductProductenFilters.PRODUCTTYPE_UUID_IN to allowedProductTypes.joinToString(","))
        }
        return searchVariables
    }

    /**
     * Get product
     * @param: id, uuid of product
     * @return: product or null (an upstream not-found becomes null; every other failure, including
     *   the authorization checks below, propagates)
     */
    suspend fun getProduct(
        authentication: PortalAuthentication,
        id: UUID,
    ): OpenProductProduct? {
        val product =
            nietGevondenAlsNull {
                openProductClient.path<Producten>().get(id = id)
            } ?: return null

        if (!isAuthorizedForProduct(authentication = authentication, product = product)) {
            throw GeenToegangException()
        }

        if (!machtigingsbereik.voor(authentication).staatToeProducttype(product.producttype.uuid)) {
            throw GeenToegangException()
        }

        return product
    }

    /**
     * Get producten by thema
     * @param: authentication, authenticated user
     * @param: themaId, uuid of the thema
     * @return: producten list of thema
     */
    suspend fun getProductenByThema(
        authentication: PortalAuthentication,
        themaId: UUID,
    ): List<OpenProductProduct> {
        val thema =
            getThema(
                authentication = authentication,
                id = themaId,
            ) ?: return emptyList()

        return getThemaProducten(
            authentication = authentication,
            thema = thema,
        )
    }

    /**
     * Get producten by thema
     * @param: authentication, authenticated user
     * @param: thema
     * @return: producten list of thema
     */
    suspend fun getThemaProducten(
        authentication: PortalAuthentication,
        thema: OpenProductThema,
    ): List<OpenProductProduct> {
        val searchVariables =
            listOf(
                OpenProductProductenFilters.THEMA_UUID to thema.uuid.toString(),
            )
        return alleProducten(authentication, searchVariables)
    }

    suspend fun getThemaLinks(
        thema: OpenProductThema,
    ): List<OpenProductLink> {
        val links = mutableListOf<OpenProductLink>()

        thema.producttypen.forEach { productType ->
            val searchVariables =
                listOf<Pair<OpenProductLinksFilters, Any>>(
                    OpenProductLinksFilters.PAGE to 1,
                    OpenProductLinksFilters.PAGE_SIZE to VOLLEDIGE_LIJST_PAGINAGROOTTE,
                    OpenProductLinksFilters.PRODUCTTYPE_UUID to productType.uuid.toString(),
                )

            links.addAll(openProductTypeClient.path<Links>().getAll(searchVariables))
        }

        return links
    }

    /**
     * Update product verbruiksobject or dataobject
     * @param: authentication, authenticated user
     * @param: productUpdate, product to update
     * @return: updated product
     */
    suspend fun updateProduct(
        authentication: PortalAuthentication,
        productUpdate: OpenProductProductUpdate,
    ): OpenProductProduct? {
        // get product, only to check if user authorized to perform this update
        getProduct(
            authentication = authentication,
            id = productUpdate.uuid,
        )

        return openProductClient.path<Producten>().patch(productUpdate = productUpdate)
    }

    /**
     * Get zaken of a thema
     * @param: authentication, authenticated user
     * @param: isOpen, boolean if a zaak is still open
     * @param: id, uuid of thema,
     * @param: language, language of the producttype, default is NL
     * @param: themaList, list of parent themas
     * @param: themas: all published themas
     * @return: list of zaken
     */
    suspend fun getThemaZaken(
        authentication: PortalAuthentication,
        isOpen: Boolean? = null,
        id: UUID,
        language: String? = null,
        themasList: List<OpenProductThema>? = null,
        themas: List<OpenProductThema> = emptyList(),
        pageSize: Int? = null,
    ): List<Zaak> {
        val themasAll = mutableListOf<OpenProductThema>()
        val collectedThemaList = mutableListOf<OpenProductThema>()
        // only do get the collectThemaHierarchyUpFromSubThema if themasList == null otherwise it is unnecessary
        if (themasList == null) {
            if (themas.isEmpty()) {
                themasAll.addAll(
                    alleThemas(authentication),
                )
            } else {
                themasAll.addAll(themas)
            }

            collectedThemaList.addAll(
                collectThemaHierarchyUpFromSubThema(
                    themaId = id,
                    themas = themasAll,
                ),
            )
        } else {
            collectedThemaList.addAll(themasList)
        }
        // 2. loop through productTypes and get zaakTypes
        val zaakTypes = mutableSetOf<UUID>()

        collectedThemaList.forEach { thema ->
            thema.producttypen.forEach {
                getProductType(
                    id = it.uuid,
                    language = language,
                )?.zaaktypen?.forEach { zaakType ->
                    zaakTypes.add(ZgwUrls.extractId(zaakType.url.uitBron("Een zaaktype in het producttype heeft geen url")))
                }
            }
        }

        // 3. alle zaken met filters; de zaakbron doorsnijdt de zaaktypen van het product met het machtigingsbereik van die bron.
        // Producten verwijzen naar zaken van de hoofdbron: de bron is hier expliciet gekozen, niet afgeleid.
        // Alle zaken of een fout: een pagina van een vaste grootte zou zaken stil achterhouden (P-17). pageSize is alleen nog een beperking van de uitvoer:
        // een voorbeeld van de nieuwste zaken, geen lijst. De aanroeper weet dat (de themapagina toont "Bekijk alle zaken" zodra het voorbeeld vol is).
        return zaakBronnen
            .hoofdbron()
            .alleZaken(
                authentication = authentication,
                isOpen = isOpen,
                zaakTypeUUIDs = zaakTypes.toList(),
            ).voorbeeldNieuwsteEerst(pageSize)
    }

    /**
     * Get taken of a thema
     * @param: authentication, authenticated user
     * @param: id, uuid of thema,
     * @param: language, language of the producttype, default is NL
     * @return: list of taken
     */
    suspend fun getThemaTaken(
        authentication: PortalAuthentication,
        id: UUID,
        language: String? = null,
        pageSize: Int? = null,
    ): List<TaakV2> {
        val themas =
            alleThemas(authentication)
        val collectedThemas =
            collectThemaHierarchyUpFromSubThema(
                themaId = id,
                themas = themas,
            )
        val taken =
            taakService.getAlleTakenV2(authentication).let { alle -> pageSize?.let { alle.take(it) } ?: alle }

        // when no tasks are found, just return immediately
        if (taken.isEmpty()) {
            return taken
        }

        val zaken =
            getThemaZaken(
                authentication = authentication,
                id = id,
                language = language,
                themasList = collectedThemas,
                themas = themas,
            )

        val searchVariables =
            listOf(
                OpenProductProductenFilters.THEMA_UUID_IN to themas.joinToString { it.uuid.toString() },
            )

        val producten =
            alleProducten(authentication, searchVariables)

        // filter out the taak which is not connected to a zaak
        return taken
            .filterNot { task ->
                !zaken.any { it.uuid.toString() == task.koppeling.value } &&
                    !producten.any { it.uuid.toString() == task.koppeling.value }
            }.sortedBy { it.verloopdatum }
    }

    /**
     * Get zaken of a product
     * @param: zaken, list of zaken
     * @return: list of zaken. One zaak that fails to load is logged and skipped (deliberate
     *   resilience - see ADR 0003) rather than failing the whole list.
     */
    suspend fun getProductZaken(
        authentication: PortalAuthentication,
        zaken: List<OpenProductUrl>,
    ): List<Zaak> =
        lijstZonderMislukteBronnen(
            items = zaken,
        ) { zaak ->
            // Een zaak bij een product is een zaak van de hoofdbron; de bron is hier expliciet gekozen, niet afgeleid.
            zaakBronnen.hoofdbron().zaak(
                authentication = authentication,
                uuid = extractId(zaak.url.uitBron("Een zaak bij het product heeft geen url")),
            )
        }.items

    /**
     * Get taken of a product
     * @param: taken, list of taken
     * @return: list of taken. One taak that fails to load is logged and skipped (deliberate
     *   resilience - see ADR 0003) rather than failing the whole list.
     */
    suspend fun getProductTaken(
        authentication: PortalAuthentication,
        taken: List<OpenProductUrl>,
    ): List<TaakV2> =
        lijstZonderMislukteBronnen(
            items = taken,
        ) { taak ->
            taakService.getTaakByIdV2(
                authentication = authentication,
                id = extractId(taak.url.uitBron("Een taak bij het product heeft geen url")),
            )
        }.items.distinct()

    /**
     * Get acties of a product
     * @param: productTypeId, uuid of producttype
     * @param: naam, naam of the acties
     * @return: list of acties
     */
    suspend fun getProductActies(
        productTypeId: UUID,
        naam: String? = null,
    ): List<OpenProductActie> {
        val extraSearchVariables =
            mutableListOf<Pair<OpenProductActiesFilters, Any>>(
                OpenProductActiesFilters.PRODUCTTYPE_UUID to productTypeId.toString(),
            )

        naam?.let {
            extraSearchVariables.add(
                OpenProductActiesFilters.NAAM to naam,
            )
        }
        return openProductTypeClient
            .path<Acties>()
            .getAll(
                listOf<Pair<OpenProductActiesFilters, Any>>(
                    OpenProductActiesFilters.PAGE to 1,
                    OpenProductActiesFilters.PAGE_SIZE to VOLLEDIGE_LIJST_PAGINAGROOTTE,
                ) + extraSearchVariables,
            )
    }

    /**
     * @return: documents of the product. One document that fails to load is logged and skipped
     *   (deliberate resilience - see ADR 0003) rather than failing the whole list.
     */
    suspend fun getOpenProductDocumenten(
        openProductProduct: OpenProductProduct,
    ): List<Document> {
        val documents =
            lijstZonderMislukteBronnen(
                items = openProductProduct.documenten,
            ) { documentUrl ->
                documentenApiService.getDocument(documentUrl.url.uitBron("Een document bij het product heeft geen url"))
            }.items
        return documentenApiService.filterDocuments(documents)
    }

    /**
     * Collect thema hierarchy up from subthema
     * @param: themaId, uuid of thema
     * @param: themas, all published themas
     * @return: list of themas
     */
    private fun collectThemaHierarchyUpFromSubThema(
        themaId: UUID,
        themas: List<OpenProductThema>? = emptyList(),
    ): List<OpenProductThema> {
        // 1. get themas, including the hoofdthema and may be their hoofdthema
        val collectedThemas = mutableSetOf<OpenProductThema>()

        val thema =
            themas?.find { it.uuid == themaId }

        if (thema == null) {
            return emptyList()
        } else {
            collectedThemas.add(thema)
        }

        // 1.5 get all the hoofdthema's
        collectedThemas.addAll(
            searchFromSubThemaUpToHoofdThema(
                thema = thema,
                themas = themas,
            ),
        )

        return collectedThemas.toList()
    }

    /**
     * Search themas from subthema all the way up to the hoofd thema
     * @param: thema
     * @param: themas, all published themas
     * @return: Results of themas
     */
    private fun searchFromSubThemaUpToHoofdThema(
        thema: OpenProductThema,
        themas: List<OpenProductThema>? = emptyList(),
    ): List<OpenProductThema> {
        val hoofdThemas = mutableListOf<OpenProductThema>()
        if (thema.hoofdThema != null) {
            val hoofdThema =
                themas?.find { it.uuid == thema.hoofdThema }
            if (hoofdThema != null) {
                hoofdThemas.add(hoofdThema)
                hoofdThemas.addAll(
                    searchFromSubThemaUpToHoofdThema(
                        thema = hoofdThema,
                        themas = themas,
                    ),
                )
            }
        }

        return hoofdThemas
    }

    /**
     * Get the eigenaar filter used for producten
     * @param: authentication, authenticated user
     * @param: themas, all published themas
     * @return: list of filters
     */
    private fun getEigenaarFilter(authentication: PortalAuthentication): List<Pair<OpenProductProductenFilters, String>> =
        when (val vertegenwoordigde = authentication.identiteit.vertegenwoordigde) {
            is Vertegenwoordigde.Burger -> {
                listOf(
                    Pair(
                        OpenProductProductenFilters.EIGENAREN_BSN,
                        vertegenwoordigde.bsn,
                    ),
                )
            }

            is Vertegenwoordigde.Bedrijf -> {
                val vestigingsNummer = vertegenwoordigde.vestigingsnummer
                if (vestigingsNummer != null) {
                    listOf(
                        Pair(
                            OpenProductProductenFilters.EIGENAREN_VESTIGINGSNUMMER,
                            vestigingsNummer,
                        ),
                    )
                } else {
                    listOf(
                        Pair(
                            OpenProductProductenFilters.EIGENAREN_KVKNUMMER,
                            vertegenwoordigde.kvkNummer,
                        ),
                    )
                }
            }
        }

    /**
     * Is user authorized to view the product
     * @param: authentication, authenticated user
     * @param: product, the product to be checked
     * @return: true or fale
     */
    private fun isAuthorizedForProduct(
        authentication: PortalAuthentication,
        product: OpenProductProduct,
    ): Boolean =
        when (val vertegenwoordigde = authentication.identiteit.vertegenwoordigde) {
            is Vertegenwoordigde.Burger -> {
                product.eigenaren.firstOrNull { it.bsn == vertegenwoordigde.bsn } != null
            }

            is Vertegenwoordigde.Bedrijf -> {
                val vestigingsNummer = vertegenwoordigde.vestigingsnummer
                if (vestigingsNummer != null) {
                    product.eigenaren.firstOrNull {
                        it.kvkNummer == vertegenwoordigde.kvkNummer &&
                            it.vestigingsnummer == vestigingsNummer
                    } != null
                } else {
                    product.eigenaren.firstOrNull { it.kvkNummer == vertegenwoordigde.kvkNummer } != null
                }
            }
        }

    /**
     * Build a thema hierarchy from a specific thema
     * @param: thema
     * @return: list of thema hierarchy
     */
    private suspend fun buildThemaHierachy(
        authentication: PortalAuthentication,
        thema: OpenProductThema,
    ): List<OpenProductThemaHierarchy> {
        val themasHierarchy = mutableListOf<OpenProductThemaHierarchy>()
        val themas =
            alleThemas(authentication)

        themasHierarchy.add(
            searchSubThemasHierarchy(
                thema = thema,
                themas = themas,
            ),
        )

        return themasHierarchy
    }

    /**
     * Search
     * @param: thema
     * @param: themas
     * @return: thema hierarchy
     */
    private fun searchSubThemasHierarchy(
        thema: OpenProductThema,
        themas: List<OpenProductThema>,
    ): OpenProductThemaHierarchy {
        val themasHierarchy = mutableListOf<OpenProductThemaHierarchy>()

        val subThemas =
            themas.toList().filter { it.hoofdThema == thema.uuid }

        subThemas.forEach {
            themasHierarchy.add(
                searchSubThemasHierarchy(
                    thema = it,
                    themas = themas,
                ),
            )
        }

        return OpenProductThemaHierarchy(
            thema = thema,
            subThemas = themasHierarchy,
        )
    }

    companion object {
        val logger = KotlinLogging.logger {}

        /** De paginagrootte waarmee een volledige lijst wordt gelezen; de pager volgt `next` voor wat er meer is (#1200). */
        private const val VOLLEDIGE_LIJST_PAGINAGROOTTE = 999
    }
}

/**
 * De eerste [pageSize] zaken op startdatum aflopend, of alle zaken (ook dan nieuwste eerst) zonder [pageSize]. Zonder deze volgorde zou het
 * afkappen een willekeurig deel van de lijst tonen in plaats van de nieuwste zaken.
 */
internal fun List<Zaak>.voorbeeldNieuwsteEerst(pageSize: Int?): List<Zaak> =
    sortedByDescending { it.startdatum }.let { gesorteerd -> pageSize?.let { gesorteerd.take(it) } ?: gesorteerd }