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

/** Eén bron die bij deze aanvraag niet antwoordde. Alleen een label voor de inwoner en een referentie voor de helpdesk, nooit een systeemnaam of foutdetail. */
export interface OntbrekendeBron {
  /** Het bronlabel uit de configuratie van de gemeente, in de taal van de inwoner. */
  bronlabel: string;
  /** Het referentienummer van de mislukte aanvraag; staat ook in de backendlogregel. */
  correlatieId?: string | null;
  /** De reden uit een gesloten opsomming van de backend (bijvoorbeeld `NIET_BEREIKBAAR`); voor diagnose, niet getoond aan de inwoner. */
  reden?: string | null;
}

/**
 * De vorm van de uitkomst "onvolledig" (ADR 0028, aanvulling #1116): er is data, maar een deel ontbreekt. Eén vorm voor beide
 * oorzaken, zodat een module hem één keer aansluit en elke lijst dezelfde melding toont:
 *
 * - `ontbrekendeBronnen`: bronnen die niet antwoordden (vandaag `ZaakPage.ontbrekendeBronnen`);
 * - `afgekapt`: de lijst is bewust of door de paginalimiet afgekapt (`Afgekapt` van de pager in core, ADR 0030, principe P-17).
 *
 * Een module geeft aan `useModuleQuery` een selector mee die uit zijn data deze vorm haalt (`opties.onvolledig`); de hook kent de
 * velden van de module niet.
 */
export interface OnvolledigeGegevens {
  ontbrekendeBronnen?: readonly OntbrekendeBron[] | null;
  afgekapt?: boolean | null;
}

/** `OnvolledigeGegevens` zoals de hook ze doorgeeft: genormaliseerd, en alleen aanwezig als er echt iets ontbreekt. */
export interface Onvolledig {
  ontbrekendeBronnen: readonly OntbrekendeBron[];
  afgekapt: boolean;
}

/**
 * Normaliseert wat een selector teruggeeft. Het resultaat is `undefined` als er niets ontbreekt: "volledig" krijgt geen melding
 * (GLOSSARY, ontbrekende bron).
 */
export const naarOnvolledig = (
  gegevens: OnvolledigeGegevens | null | undefined,
): Onvolledig | undefined => {
  const ontbrekendeBronnen = gegevens?.ontbrekendeBronnen ?? [];
  const afgekapt = gegevens?.afgekapt === true;
  return ontbrekendeBronnen.length > 0 || afgekapt
    ? { ontbrekendeBronnen, afgekapt }
    : undefined;
};
