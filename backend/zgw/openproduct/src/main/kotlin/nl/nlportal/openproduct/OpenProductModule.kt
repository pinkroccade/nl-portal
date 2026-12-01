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
import nl.nlportal.zakenapi.client.ZakenApiClient
import nl.nlportal.zgw.taak.TAAK_MODULE

/**
 * De permission-flag van de openproductmodule: `permission.openproduct.enabled`. De `OpenProductService` gebruikt de zaken-, taak- en
 * documentenservices (onderzoek #145), dus de module vereist taak (met de Objecten API) en documentenapis en is alleen bruikbaar voor een
 * tenant met `koppelingen.zakenapi`. Openproduct heeft zelf nog geen tenantconfiguratie (`modules.openproduct`, T17, uitgesteld): de bron
 * komt nog uit gedeelde instellingen; daarom blijft `NietGemigreerdeModule` het opstarten weigeren bij meer dan één tenant.
 */
val OPENPRODUCT_MODULE =
    ModuleFlag(
        "openproduct",
        requires = listOf(TAAK_MODULE, DOCUMENTENAPIS_MODULE),
        koppelingen = setOf(ZakenApiClient.MODULE),
    )