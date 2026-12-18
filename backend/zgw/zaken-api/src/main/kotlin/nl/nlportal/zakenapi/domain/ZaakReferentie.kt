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
package nl.nlportal.zakenapi.domain

import java.util.UUID

/**
 * De verwijzing naar een zaak: de bronsleutel (`modules.zaken.bronnen[].sleutel`) en de UUID van de zaak in die bron. Een UUID
 * zonder bron is niet eenduidig: twee bronnen kunnen dezelfde UUID kennen. Een verwijzing zonder bron (de oude route
 * `/zaken/zaak/:id`) wordt bij de ingang één keer opgelost naar de hoofdbron (`ZaakBronnen.referentie`); binnen de backend draagt een
 * referentie altijd een bron.
 *
 * De referentie bevat nooit een BSN, KvK-nummer of URL (ZB-Z1): de identiteit komt uit de sessie.
 */
data class ZaakReferentie(
    val bron: BronSleutel,
    val uuid: UUID,
)