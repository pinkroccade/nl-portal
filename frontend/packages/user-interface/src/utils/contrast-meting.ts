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
import { formatHex, formatRgb, parse, rgb, type Rgb } from "culori";

const WIT: Rgb = { mode: "rgb", r: 1, g: 1, b: 1 };

/** Legt `boven` (met zijn dekking) over `onder`; de uitkomst is dekkend. */
const meng = (boven: Rgb, onder: Rgb): Rgb => {
  const alpha = boven.alpha ?? 1;
  return {
    mode: "rgb",
    r: boven.r * alpha + onder.r * (1 - alpha),
    g: boven.g * alpha + onder.g * (1 - alpha),
    b: boven.b * alpha + onder.b * (1 - alpha),
  };
};

const lees = (kleur: string): Rgb | undefined => {
  const gelezen = kleur ? parse(kleur) : undefined;
  return gelezen ? rgb(gelezen) : undefined;
};

/**
 * De werkelijke achtergrond van een element: de `background-color`s omhoog in de boom, tot de eerste dekkende, gemengd van
 * onder naar boven; terugval wit (de standaardachtergrond van de browser). `undefined` zodra een laag een afbeelding of
 * verloop heeft: dat wordt niet gemeten, en wit aannemen zou stil een onjuist resultaat geven.
 */
const effectieveAchtergrond = (element: Element): Rgb | undefined => {
  const lagen: Rgb[] = [];
  let dekkend = false;
  for (
    let huidig: Element | null = element;
    huidig && !dekkend;
    huidig = huidig.parentElement
  ) {
    const stijl = window.getComputedStyle(huidig);
    if (stijl.backgroundImage && stijl.backgroundImage !== "none")
      return undefined;
    const kleur = lees(stijl.backgroundColor);
    if (kleur && (kleur.alpha ?? 1) > 0) {
      lagen.push(kleur);
      dekkend = (kleur.alpha ?? 1) >= 1;
    }
  }
  return lagen.reduceRight((onder, boven) => meng(boven, onder), WIT);
};

/**
 * Een `outline-color` zonder zichtbare omtrek is geen focusrand: bij `outline-style: none` of breedte 0 berekent de browser
 * de kleur toch (standaard `currentcolor`) en zou de meting een rand tonen die de inwoner niet ziet.
 */
const heeftZichtbareOmtrek = (stijl: CSSStyleDeclaration): boolean =>
  !["", "none", "hidden"].includes(stijl.outlineStyle) &&
  parseFloat(stijl.outlineWidth) > 0;

/**
 * Meet een kleurpaar zoals de inwoner het ziet: de berekende voorgrondkleur (`color` of `outline-color`, dus met `var()`-ketens
 * en `thema.stijl` al opgelost) over de effectieve achtergrond. `undefined` als het paar niet te meten is.
 */
export const meetKleurpaar = (
  element: Element,
  eigenschap: "color" | "outlineColor",
): { voorgrond: string; achtergrond: string } | undefined => {
  const achtergrond = effectieveAchtergrond(element);
  const stijl = window.getComputedStyle(element);
  if (eigenschap === "outlineColor" && !heeftZichtbareOmtrek(stijl))
    return undefined;
  const voorgrond = lees(stijl[eigenschap]);
  if (!achtergrond || !voorgrond) return undefined;
  return {
    voorgrond: formatRgb(meng(voorgrond, achtergrond)),
    achtergrond: formatRgb(achtergrond),
  };
};

/** Een gemeten kleur (zoals `meetKleurpaar` die teruggeeft) als hexcode, voor weergave als tekst; `undefined` als het geen kleur is. */
export const naarHex = (kleur: string): string | undefined => {
  const gelezen = lees(kleur);
  return gelezen ? formatHex(gelezen) : undefined;
};
