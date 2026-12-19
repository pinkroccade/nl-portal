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
import { afterEach, describe, expect, it } from "vitest";
import { meetKleurpaar, naarHex } from "../../utils/contrast-meting";

/** Bouwt een boom met inline stijlen; jsdom berekent ze zoals een browser dat voor inline stijl doet. */
const bouw = (stijlen: string[]) => {
  let ouder: HTMLElement = document.body;
  for (const stijl of stijlen) {
    const kind = document.createElement("div");
    kind.setAttribute("style", stijl);
    ouder.appendChild(kind);
    ouder = kind;
  }
  return ouder;
};

describe("meetKleurpaar", () => {
  afterEach(() => {
    document.body.innerHTML = "";
  });

  it("neemt de eerste dekkende achtergrond omhoog in de boom", () => {
    const element = bouw([
      "background-color: rgb(0, 0, 255)",
      "color: rgb(255, 255, 255)",
    ]);

    expect(meetKleurpaar(element, "color")).toEqual({
      voorgrond: "rgb(255, 255, 255)",
      achtergrond: "rgb(0, 0, 255)",
    });
  });

  it("valt terug op wit als er nergens een achtergrond staat", () => {
    const element = bouw(["color: rgb(0, 0, 0)"]);

    expect(meetKleurpaar(element, "color")?.achtergrond).toBe(
      "rgb(255, 255, 255)",
    );
  });

  it("mengt een halfdoorzichtige achtergrond met de laag eronder", () => {
    // Zwart met 50% dekking op wit is grijs (127,5 per kanaal).
    const element = bouw([
      "background-color: rgb(255, 255, 255)",
      "background-color: rgba(0, 0, 0, 0.5)",
    ]);

    const achtergrond = meetKleurpaar(element, "color")?.achtergrond ?? "";
    expect(achtergrond).toMatch(/^rgb\(12[78], 12[78], 12[78]\)$/);
  });

  it("mengt een halfdoorzichtige voorgrond met de achtergrond", () => {
    const element = bouw([
      "background-color: rgb(255, 255, 255)",
      "color: rgba(0, 0, 0, 0.5)",
    ]);

    expect(meetKleurpaar(element, "color")?.voorgrond).toMatch(
      /^rgb\(12[78], 12[78], 12[78]\)$/,
    );
  });

  it("meldt een achtergrondafbeelding of verloop als niet te meten", () => {
    const element = bouw([
      "background-image: linear-gradient(red, blue)",
      "color: rgb(255, 255, 255)",
    ]);

    expect(meetKleurpaar(element, "color")).toBeUndefined();
  });

  it("meldt een focusrand zonder zichtbare omtrek als niet te meten", () => {
    const geen = bouw(["outline: none; outline-color: rgb(0, 0, 0)"]);
    expect(meetKleurpaar(geen, "outlineColor")).toBeUndefined();

    const nul = bouw(["outline: 0px solid rgb(0, 0, 0)"]);
    expect(meetKleurpaar(nul, "outlineColor")).toBeUndefined();
  });

  it("meet de focusrand van een zichtbare omtrek over de achtergrond", () => {
    const element = bouw([
      "background-color: rgb(255, 255, 255)",
      "outline: 3px dashed rgb(0, 0, 255)",
    ]);

    expect(meetKleurpaar(element, "outlineColor")).toEqual({
      voorgrond: "rgb(0, 0, 255)",
      achtergrond: "rgb(255, 255, 255)",
    });
  });
});

describe("naarHex", () => {
  it("geeft een gemeten rgb-kleur als hexcode in kleine letters", () => {
    expect(naarHex("rgb(0, 74, 145)")).toBe("#004a91");
    expect(naarHex("rgb(255, 255, 255)")).toBe("#ffffff");
  });

  it("rondt een gemengde kleur af naar het dichtstbijzijnde kanaal", () => {
    expect(naarHex("rgb(127.5, 127.5, 127.5)")).toBe("#808080");
  });

  it("geeft undefined voor tekst die geen kleur is, in plaats van een verzonnen waarde", () => {
    expect(naarHex("niet-een-kleur")).toBeUndefined();
    expect(naarHex("")).toBeUndefined();
  });
});
