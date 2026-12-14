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
package nl.nlportal.openproduct

import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.documentenapi.DOCUMENTENAPIS_MODULE
import nl.nlportal.openproduct.client.OpenProductClient
import nl.nlportal.openproduct.client.OpenProductTypeClient
import nl.nlportal.openproduct.tenant.OpenProductTenantConfiguratie
import nl.nlportal.zakenapi.client.ZakenApiClient
import nl.nlportal.zgw.taak.TAAK_MODULE

/**
 * De permission-flag van de openproductmodule: `permission.openproduct.enabled`. De `OpenProductService` gebruikt de zaken-, taak- en
 * documentenservices (onderzoek #145), dus de module vereist taak (met de Objecten API) en documentenapis en is alleen bruikbaar voor een
 * tenant met `koppelingen.zakenapi`, `koppelingen.openproduct` en `koppelingen.openproduct-producttypen` en `modules.openproduct` in het tenantbestand
 * (ADR 0021, 0026). De koppeling `openproduct-dmn` is optioneel: zonder haar vallen alleen de beslissingen van productacties weg.
 */
val OPENPRODUCT_MODULE =
    ModuleFlag(
        "openproduct",
        requires = listOf(TAAK_MODULE, DOCUMENTENAPIS_MODULE),
        koppelingen = setOf(ZakenApiClient.MODULE, OpenProductClient.MODULE, OpenProductTypeClient.MODULE),
        moduleConfiguratie = OpenProductTenantConfiguratie.NAAM,
        bronnen = setOf(ZakenApiClient.MODULE, OpenProductTenantConfiguratie.NAAM),
    )