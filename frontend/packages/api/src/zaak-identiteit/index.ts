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
/**
 * Publieke ingang van de zaakidentiteit-module (epic #1086).
 *
 * Een zaak wordt overal in de frontend aangeduid met een ZaakReferentie (uuid, bron optioneel). Zonder bron geldt de
 * hoofdbron. Paden, cachesleutels, lijstsleutels en documentpaden worden uitsluitend hier afgeleid, zodat de
 * bronsleutel straks op één plek bijkomt. Importeer vanuit dit bestand en niet uit de submodule.
 *
 * Afspraken voor wie deze module uitbreidt:
 * - Alle functies zijn puur en zonder bijwerkingen, zodat ze zonder mocks te testen zijn.
 * - Een verwijzing zonder bron blijft hetzelfde pad en dezelfde sleutel opleveren als vóór de komst van meerdere
 *   zaakbronnen; bestaande koppelingen, bladwijzers en cache-items blijven dus werken.
 * - Een nieuwe vorm van identiteit (bijvoorbeeld de bronsleutel in de route) komt hier en nergens anders, en krijgt
 *   in dezelfde wijziging een test voor de variant met en zonder bron.
 * - Gebruik in componenten geen losse tekenreeksen voor routes of documentpaden; roep de functies uit deze module aan.
 */
export * from "./zaak-identiteit";
