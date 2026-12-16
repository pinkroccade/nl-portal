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
package nl.nlportal.afval

import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.haalcentraalbrp.BRP_MODULE

/** De naam van de koppeling van de afvalmodule in het tenantbestand (`koppelingen.afval`: url en sleutel). */
object AfvalKoppeling {
    const val NAAM = "afval"
}

/**
 * De permission-flag van de afvalmodule: `permission.afval.enabled`. Afval heeft per gemeente een koppeling
 * (`koppelingen.afval`) en een optioneel `modules.afval` (alleen `contactUrl`); de module is bruikbaar voor een tenant met die koppeling (ADR 0021, 0026).
 * De BRP-module is een harde afhankelijkheid: het woonadres komt uit de BRP.
 */
val AFVAL_MODULE = ModuleFlag("afval", requires = listOf(BRP_MODULE), koppelingen = setOf(AfvalKoppeling.NAAM), bronnen = setOf(AfvalKoppeling.NAAM))