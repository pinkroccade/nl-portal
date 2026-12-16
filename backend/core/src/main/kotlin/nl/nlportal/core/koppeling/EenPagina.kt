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

/*
 * Bewust één pagina lezen (ADR 0030, besluit 7 en 8; principe P-17; ticket #1191).
 *
 * Een lijst uit een bron is hier of volledig, of bewust één pagina. Volledig lezen gaat via de pager van
 * KoppelingClient (pagesTotGrens, volledigOfFout), die `next` volgt en een afkap meldt. Wie maar één pagina nodig
 * heeft, leest die pagina niet meer rechtstreeks uit `ResultPage.results`: een rauwe `results` is niet te
 * onderscheiden van een vergeten `next`, en de bron kan meer hebben dan de pagina laat zien. De twee functies hieronder
 * maken de bedoeling zichtbaar in de code en laten `next` bewust liggen: er wordt niets gevolgd en niets afgekapt
 * gemeld, omdat de aanroeper geen volledige lijst belooft.
 *
 * De ArchUnit-regel PagineringRegels.resultsAlleenViaHelper laat buiten core alleen deze twee functies toe. Beide
 * functies zijn bewust geen inline-functies: een inline functie zou de rauwe lezing in de aanroeper bijschrijven.
 */

/**
 * De items van de pagina die de aanroeper zelf aanvroeg, omdat de gebruiker pagineert (paginanummer en paginagrootte komen van de
 * gebruiker of van de GraphQL-query) en het totaal (`count`) apart meegaat. `next` blijft liggen: de gebruiker vraagt de volgende pagina
 * zelf.
 */
fun <T> ResultPage<T>.gebruikerPagineert(): List<T> = results

/**
 * De items van de eerste pagina, omdat de aanroeper bewust niet meer dan die pagina nodig heeft (een zoekopdracht met een vaste
 * paginagrootte, of een opzoeking van één item). `next` blijft liggen. Heeft de aanroeper de hele lijst nodig, gebruik dan de pager en
 * geef de gebruiker een onvolledigheidsmelding bij een afkap; deze functie belooft geen volledigheid.
 */
fun <T> ResultPage<T>.bewustEerstePagina(): List<T> = results