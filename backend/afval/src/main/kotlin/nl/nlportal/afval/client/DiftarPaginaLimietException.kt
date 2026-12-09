/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.afval.client

/**
 * Diftar gaf na [DiftarClient.MAX_PAGINAS] pagina's nog een `next`-link; de client volgt die niet. De melding is vast en
 * noemt geen adres of URL.
 */
class DiftarPaginaLimietException : RuntimeException("Diftar geeft meer dan ${DiftarClient.MAX_PAGINAS} pagina's")