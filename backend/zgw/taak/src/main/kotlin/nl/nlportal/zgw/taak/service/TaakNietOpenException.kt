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
package nl.nlportal.zgw.taak.service

/**
 * De taak is niet (meer) open en kan daarom niet worden afgerond.
 *
 * De melding noemt geen taak-ID: die hoort niet in een antwoord aan de inwoner. De GraphQL-laag vertaalt deze
 * uitzondering naar een onbekende fout, zoals de vroegere statusfout met 400 dat deed. Gooi hem alleen vanuit
 * `TaakService`, nadat het object is opgehaald en het taaktype en de status zijn gecontroleerd.
 */
class TaakNietOpenException : RuntimeException("Taak is niet open en kan niet afgerond worden")