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
package nl.nlportal.commonground.authentication.bff

import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder

/**
 * Een fixture van [nl.nlportal.architecture.AuthenticatiePadRulesProofTest]: een klas in het BFF-pakket met `LogoutToken` in de naam die een
 * decoder gebruikt, zoals een filter dat een Bearer-token als logout-token behandelt. De uitzondering voor de logout-validatie is een
 * exacte set klassen en geen naamafspraak, dus de regel moet hem vangen. Deze klas staat alleen in testcode en bestaat niet in productie.
 */
class LogoutTokenBearerFilter(
    private val decoder: ReactiveJwtDecoder,
) {
    fun decoder() = decoder
}