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
import { describe, it, expect } from "vitest";
import { testPaths } from "../../providers/TestProvider";

// De testpaden moeten dezelfde vorm hebben als die van app (#893): thema, producttype en id.
describe("testPaths", () => {
  it.each([
    [
      "themeDetails",
      "/:type/:productTypeSlug/:id",
      "/parkeren/vergunningen/p-1",
    ],
    [
      "themeHistory",
      "/:type/:productTypeSlug/:id/geschiedenis",
      "/parkeren/vergunningen/p-1/geschiedenis",
    ],
    [
      "themeMutate",
      "/:type/:productTypeSlug/:id/wijzig",
      "/parkeren/vergunningen/p-1/wijzig",
    ],
  ] as const)(
    "%s geeft het routepatroon en het pad naar één product",
    (naam, patroon, pad) => {
      expect(testPaths[naam]()).toBe(patroon);
      expect(testPaths[naam]("parkeren", "vergunningen", "p-1")).toBe(pad);
    },
  );
});
