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
import { parse, wcagContrast } from "culori";

/** Soort onderdeel bepaalt de vereiste ratio: gewone tekst 4,5:1; grote tekst en UI-onderdelen 3:1 (WCAG 2.2, SC 1.4.3 en 1.4.11). */
export type ContrastSoort = "tekst" | "ui";

export interface ContrastUitkomst {
  ratio: number;
  vereist: number;
  voldoet: boolean;
  /** Vereiste ratio voor AAA (7:1 gewone tekst, 4,5:1 groot/UI), als ruimte-indicator. */
  vereistAAA: number;
  voldoetAAA: boolean;
}

const VEREIST_AA: Record<ContrastSoort, number> = { tekst: 4.5, ui: 3 };
const VEREIST_AAA: Record<ContrastSoort, number> = { tekst: 7, ui: 4.5 };

/** Beoordeelt een kleurpaar (elke CSS-kleurnotatie); `undefined` als een kleur niet te lezen is. */
export const beoordeelContrast = (
  voorgrond: string,
  achtergrond: string,
  soort: ContrastSoort,
): ContrastUitkomst | undefined => {
  const voor = parse(voorgrond);
  const achter = parse(achtergrond);
  if (!voor || !achter) return undefined;
  const ratio = wcagContrast(voor, achter);
  return {
    ratio,
    vereist: VEREIST_AA[soort],
    voldoet: ratio >= VEREIST_AA[soort],
    vereistAAA: VEREIST_AAA[soort],
    voldoetAAA: ratio >= VEREIST_AAA[soort],
  };
};
