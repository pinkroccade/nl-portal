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
import { MAIN_NAV_SECTIONS, nav } from "./sections";

const SECTION_PATHS = nav.map((n) => n.link);

describe("site navigation structure (ADR 0029)", () => {
  it("has exactly the five main sections, Compliance last", () => {
    expect([...MAIN_NAV_SECTIONS]).toEqual([
      "Architectuur",
      "Gebruik & inrichting",
      "Hosting & configuratie",
      "Development",
      "Compliance",
    ]);
  });

  it("puts every main section in the main nav", () => {
    expect(nav.map((item) => item.text)).toEqual([...MAIN_NAV_SECTIONS]);
  });

  it("links Compliance to its own section", () => {
    const compliance = nav.find((item) => item.text === "Compliance");
    expect(compliance?.link).toMatch(/^\/compliance\//);
  });
});

describe("site config wiring (ADR 0029)", () => {
  it("has a sidebar for each main section", async () => {
    const { sidebar } = await import("./sidebar");
    expect(Object.keys(sidebar).sort()).toEqual([...SECTION_PATHS].sort());
  });

  it("no longer puts Compliance in the footer", async () => {
    const config = (await import("./config")).default;
    expect(config.themeConfig?.footer?.message).toBeUndefined();
  });
});
