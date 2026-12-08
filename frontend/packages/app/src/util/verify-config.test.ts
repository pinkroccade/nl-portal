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
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

/**
 * Zet de runtime-configuratie op window en laad verifyConfig opnieuw: config.ts leest window bij
 * het importeren, dus een verse import is de enige manier om een andere configuratie te toetsen.
 */
const laadVerifyConfig = async (config: {
  GRAPHQL_URI?: string;
  REST_URI?: string;
}) => {
  const w = window as unknown as Record<string, string | undefined>;
  w.GRAPHQL_URI = config.GRAPHQL_URI;
  w.REST_URI = config.REST_URI;

  vi.resetModules();
  return (await import("./verify-config")).default;
};

describe("verifyConfig", () => {
  beforeEach(() => {
    vi.spyOn(console, "error").mockImplementation(() => {});
    vi.spyOn(console, "log").mockImplementation(() => {});
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("geeft undefined terug en logt niets als GRAPHQL_URI en REST_URI gezet zijn", async () => {
    const verifyConfig = await laadVerifyConfig({
      GRAPHQL_URI: "/graphql",
      REST_URI: "/api",
    });

    expect(verifyConfig()).toBeUndefined();
    expect(console.error).not.toHaveBeenCalled();
    expect(console.log).not.toHaveBeenCalled();
  });

  it.each([
    ["GRAPHQL_URI", { GRAPHQL_URI: undefined, REST_URI: "/api" }],
    ["GRAPHQL_URI", { GRAPHQL_URI: "", REST_URI: "/api" }],
    ["REST_URI", { GRAPHQL_URI: "/graphql", REST_URI: undefined }],
    ["REST_URI", { GRAPHQL_URI: "/graphql", REST_URI: "" }],
  ])(
    "geeft de naam van de lege of ontbrekende variabele %s terug en meldt die met console.error",
    async (naam, config) => {
      const verifyConfig = await laadVerifyConfig(config);

      expect(verifyConfig()).toBe(naam);
      expect(console.error).toHaveBeenCalledTimes(1);
      expect(console.error).toHaveBeenCalledWith(expect.stringContaining(naam));
      expect(console.log).not.toHaveBeenCalled();
    },
  );
});
