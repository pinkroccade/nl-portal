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
 * De ingelogde gebruiker mag de gevraagde gegevens niet zien of wijzigen (403-semantiek): de identiteit is bekend, de
 * machtiging ontbreekt. GraphQL geeft daarvoor de code `GEEN_TOEGANG`, REST een 403. Services gooien deze in plaats van een
 * `ResponseStatusException`. De melding is vast en noemt nooit het gevraagde object: dat zou bestaan of niet bestaan verraden.
 */
class GeenToegangException : RuntimeException("Geen toegang")