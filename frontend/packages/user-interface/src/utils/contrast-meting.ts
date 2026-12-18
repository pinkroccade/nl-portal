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
import { parse } from "culori";

const WIT = "rgb(255, 255, 255)";

/**
 * De werkelijke achtergrond van een element: de eerste niet-doorzichtige `background-color` omhoog in de boom,
 * terugval wit (de standaardachtergrond van de browser). Achtergrondafbeeldingen en verlopen worden niet gemeten.
 */
export const effectieveAchtergrond = (element: Element): string => {
  for (
    let huidig: Element | null = element;
    huidig;
    huidig = huidig.parentElement
  ) {
    const kleur = window.getComputedStyle(huidig).backgroundColor;
    const gelezen = kleur ? parse(kleur) : undefined;
    if (gelezen && (gelezen.alpha ?? 1) > 0) return kleur;
  }
  return WIT;
};

/** De berekende kleur (`color` of `outline-color`) van een element, zoals de inwoner hem ziet: `var()`-ketens en `thema.stijl` zijn dan al opgelost. */
export const berekendeKleur = (
  element: Element,
  eigenschap: "color" | "outlineColor",
): string => window.getComputedStyle(element)[eigenschap];
