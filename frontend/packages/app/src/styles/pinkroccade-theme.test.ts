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
import { describe, expect, it } from "vitest";
import themaCss from "./pinkroccade-theme.css?raw";

// Bewaakt P-11 (toegankelijkheid) voor het demothema (#872), WCAG 2.2 AA: tekst >= 4.5:1 (1.4.3),
// UI-onderdelen >= 3:1 (1.4.11). Metadata houdt de in #872 afgesproken marge van 5:1.
const THEMA_SELECTOR = "html.pinkroccade-theme";
const TEKST = 4.5;
const METADATA = 5;
const UI_ONDERDEEL = 3;

const leesThema = (): Map<string, string> => {
  const css = themaCss.replace(/\/\*[\s\S]*?\*\//g, "");
  const start = css.indexOf(`${THEMA_SELECTOR} {`);
  if (start < 0) throw new Error(`Geen blok '${THEMA_SELECTOR}' gevonden`);
  const blok = css.slice(css.indexOf("{", start) + 1, css.indexOf("}", start));
  const tokens = new Map<string, string>();
  for (const declaratie of blok.split(";")) {
    const scheiding = declaratie.indexOf(":");
    if (scheiding < 0) continue;
    tokens.set(
      declaratie.slice(0, scheiding).trim(),
      // Prettier breekt lange var()-waarden over regels af: "var(\n  --x\n)" wordt "var(--x)".
      declaratie
        .slice(scheiding + 1)
        .replace(/\s+/g, " ")
        .replace(/\(\s+/g, "(")
        .replace(/\s+\)/g, ")")
        .trim(),
    );
  }
  return tokens;
};

const tokens = leesThema();

// Volgt var()-ketens binnen het thema tot een hexkleur; het thema moet op zichzelf staan.
const kleur = (token: string): string => {
  const waarde = tokens.get(token);
  if (waarde === undefined) throw new Error(`${token} ontbreekt in het thema`);
  const verwijzing = /^var\((--[a-z0-9-]+)\)$/.exec(waarde);
  if (verwijzing) return kleur(verwijzing[1]);
  const hex = /^#([0-9a-f]{3}|[0-9a-f]{6})$/i.exec(waarde)?.[1].toLowerCase();
  if (!hex) throw new Error(`${token} is geen hexkleur of var(): ${waarde}`);
  // Stylelint eist de korte notatie waar dat kan (#fff); reken met de lange.
  return `#${hex.length === 3 ? [...hex].map((c) => c + c).join("") : hex}`;
};

// Relatieve luminantie en contrastratio volgens WCAG 2.2, definities bij 1.4.3.
const luminantie = (hex: string): number => {
  const [r, g, b] = [1, 3, 5].map((i) => {
    const kanaal = parseInt(hex.slice(i, i + 2), 16) / 255;
    return kanaal <= 0.04045
      ? kanaal / 12.92
      : ((kanaal + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};

const contrast = (a: string, b: string): number => {
  const [licht, donker] = [luminantie(a), luminantie(b)].sort((x, y) => y - x);
  return (licht + 0.05) / (donker + 0.05);
};

describe("contrastberekening", () => {
  it("geeft de bekende WCAG-waarden", () => {
    expect(contrast("#000000", "#ffffff")).toBeCloseTo(21, 5);
    expect(contrast("#767676", "#ffffff")).toBeCloseTo(4.54, 2);
  });
});

type Paar = { voorgrond: string; achtergrond: string; minimum: number };

const opWit = (minimum: number, ...voorgronden: string[]): Paar[] =>
  voorgronden.map((voorgrond) => ({
    voorgrond,
    achtergrond: "--pinkroccade-wit",
    minimum,
  }));

const paren: Paar[] = [
  ...opWit(
    TEKST,
    "--utrecht-heading-1-color",
    "--utrecht-heading-color",
    "--utrecht-heading-2-color",
    "--utrecht-heading-3-color",
    "--utrecht-heading-4-color",
    "--utrecht-heading-5-color",
    "--nlportal-heading-5-color",
    "--utrecht-link-color",
    "--utrecht-link-hover-color",
    "--denhaag-link-color",
    "--denhaag-link-hover-color",
    "--utrecht-button-secondary-action-color",
    "--denhaag-side-navigation-link-active-color",
    "--denhaag-side-navigation-link-hover-color",
    "--denhaag-pagination-button-current-color",
    "--utrecht-table-header-cell-color",
  ),
  ...opWit(
    METADATA,
    "--utrecht-data-list-item-key-color",
    "--utrecht-form-field-description-color",
    "--denhaag-description-list-color",
    "--denhaag-case-card-list-context-color",
    "--denhaag-case-card-list-subtitle-color",
  ),
  ...opWit(
    UI_ONDERDEEL,
    "--utrecht-button-secondary-action-border-color",
    "--denhaag-tabs-tab-indicator-border-color",
  ),
  {
    voorgrond: "--nl-portal-color-tekst-ondersteunend",
    achtergrond: "--pinkroccade-lichtgrijs",
    minimum: METADATA,
  },
  ...[
    "--utrecht-button-primary-action-background-color",
    "--utrecht-button-primary-action-hover-background-color",
  ].map((achtergrond) => ({
    voorgrond: "--utrecht-button-primary-action-color",
    achtergrond,
    minimum: TEKST,
  })),
  ...[
    "--denhaag-button-primary-action-background-color",
    "--denhaag-button-primary-action-hover-background-color",
  ].map((achtergrond) => ({
    voorgrond: "--denhaag-button-primary-action-color",
    achtergrond,
    minimum: TEKST,
  })),
  {
    voorgrond: "--utrecht-badge-counter-color",
    achtergrond: "--utrecht-badge-counter-background-color",
    minimum: TEKST,
  },
  ...["--denhaag-footer-color", "--denhaag-footer-heading-color"].map(
    (voorgrond) => ({
      voorgrond,
      achtergrond: "--denhaag-footer-background-color",
      minimum: TEKST,
    }),
  ),
];

describe("demothema pinkroccade", () => {
  it("zet pink als accent op de hoofdtitel en donkerblauw als primair", () => {
    expect(kleur("--utrecht-heading-1-color")).toBe("#e2007a");
    expect(kleur("--utrecht-heading-2-color")).toBe("#004a91");
    expect(kleur("--utrecht-button-primary-action-background-color")).toBe(
      "#004a91",
    );
  });

  it.each(paren)(
    "$voorgrond op $achtergrond haalt minimaal $minimum:1",
    ({ voorgrond, achtergrond, minimum }) => {
      expect(
        contrast(kleur(voorgrond), kleur(achtergrond)),
      ).toBeGreaterThanOrEqual(minimum);
    },
  );
});
