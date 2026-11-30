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
package nl.nlportal.openklant

import nl.nlportal.core.modulegate.ModuleFlag

/**
 * De permission-flag van de openklantmodule: `permission.openklant.enabled`. Openklant heeft geen vereiste modules en nog geen
 * tenantconfiguratie (`modules.openklant`) of koppeling in het tenantbestand (T16, uitgesteld): "bruikbaar" is hier de flag. De
 * bron komt nog uit gedeelde instellingen; daarom blijft `NietGemigreerdeModule` het opstarten weigeren bij meer dan één tenant.
 */
val OPENKLANT_MODULE = ModuleFlag("openklant")