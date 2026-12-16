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
package nl.nlportal.core.koppeling

/**
 * Het gevraagde object bestaat niet, of hoort niet bij deze tenant of dit objecttype (404-semantiek). Voor de inwoner is dat dezelfde
 * weigering als een 404 van een bron: GraphQL geeft `GEEN_TOEGANG`, REST een 404 `GEEN_TOEGANG`, zodat bestaan of niet bestaan niet verraden
 * wordt. Een service gooit deze in plaats van een `ResponseStatusException`. De melding is vast en noemt nooit het object.
 *
 * Gebruik: een aanroeper die `nietGevondenAlsNull` van de `KoppelingClient` krijgt en daarna null terugkrijgt, gooit deze uitzondering
 * ("niet gevonden" is geen storing van de bron en telt dus niet mee voor de modulestatus). Een 401 of 403 van de bron is nooit een
 * `NietGevondenException`: dat blijft een `KoppelingException` met soort `TOEGANG_GEWEIGERD`.
 */
class NietGevondenException : RuntimeException("Niet gevonden")