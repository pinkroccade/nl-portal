/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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
import { veiligeExterneUrl } from "../../utils/externe-url";

describe("veiligeExterneUrl", () => {
  it("accepteert een https-URL", () => {
    expect(veiligeExterneUrl("https://ok.example/pad")?.href).toBe(
      "https://ok.example/pad",
    );
  });

  it("accepteert http voor lokale ontwikkeling", () => {
    expect(veiligeExterneUrl("http://localhost:8080")?.hostname).toBe(
      "localhost",
    );
    expect(veiligeExterneUrl("http://127.0.0.1:8080")?.hostname).toBe(
      "127.0.0.1",
    );
    expect(veiligeExterneUrl("http://app.localhost")?.hostname).toBe(
      "app.localhost",
    );
  });

  it.each([
    ["javascript:alert(1)"],
    ["data:text/html,x"],
    ["http://evil.example"],
    ["http://notlocalhost.example"],
    ["//evil.example"],
    ["/relatief"],
    ["https://user:pw@host"],
    ["https://user@host"],
    [""],
  ])("weigert %s", (url) => {
    expect(veiligeExterneUrl(url)).toBeUndefined();
  });

  it("codeert parameters en behoudt de bestaande query", () => {
    const url = veiligeExterneUrl("https://ok.example/form?a=1", {
      initial_data_reference: "x&y=z #1",
    });
    expect(url?.searchParams.get("a")).toBe("1");
    expect(url?.searchParams.get("initial_data_reference")).toBe("x&y=z #1");
    expect(url?.searchParams.has("y")).toBe(false);
    expect(url?.href).toBe(
      "https://ok.example/form?a=1&initial_data_reference=x%26y%3Dz+%231",
    );
  });
});
