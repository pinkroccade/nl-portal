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
import { beoordeelContrast } from "../../utils/contrast";

describe("beoordeelContrast", () => {
  it("geeft 21:1 voor zwart op wit", () => {
    const uitkomst = beoordeelContrast("#000000", "#ffffff", "tekst");
    expect(uitkomst?.ratio).toBeCloseTo(21, 1);
    expect(uitkomst?.voldoet).toBe(true);
    expect(uitkomst?.voldoetAAA).toBe(true);
  });

  it("geeft 1:1 voor wit op wit", () => {
    const uitkomst = beoordeelContrast("#fff", "#fff", "tekst");
    expect(uitkomst?.ratio).toBeCloseTo(1, 5);
    expect(uitkomst?.voldoet).toBe(false);
  });

  it("vereist 4,5:1 voor gewone tekst en laat net daarboven slagen", () => {
    // #767676 op wit is 4,54:1, #777777 op wit is 4,48:1 (bekende WCAG-grens)
    expect(beoordeelContrast("#767676", "#fff", "tekst")).toMatchObject({
      vereist: 4.5,
      voldoet: true,
    });
    expect(beoordeelContrast("#777777", "#fff", "tekst")).toMatchObject({
      vereist: 4.5,
      voldoet: false,
    });
  });

  it("vereist 3:1 voor grote tekst en UI-onderdelen", () => {
    expect(beoordeelContrast("#777777", "#fff", "ui")).toMatchObject({
      vereist: 3,
      voldoet: true,
    });
  });

  it("onderscheidt AA en AAA (7:1 voor gewone tekst)", () => {
    // #595959 op wit is 7,0:1; #666666 is 5,74:1
    expect(beoordeelContrast("#666666", "#fff", "tekst")).toMatchObject({
      voldoet: true,
      voldoetAAA: false,
    });
  });

  it("leest moderne CSS-notaties", () => {
    expect(
      beoordeelContrast("rgb(0 0 0 / 1)", "oklch(1 0 0)", "tekst")?.voldoet,
    ).toBe(true);
  });

  it("geeft undefined voor een kleur die niet te lezen is", () => {
    expect(beoordeelContrast("geen-kleur", "#fff", "tekst")).toBeUndefined();
  });
});
