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
import { Linter } from "eslint";
import { describe, expect, it } from "vitest";
// @ts-expect-error plain .mjs module without type declarations
import { browserPlatformConfig } from "./browser-platform.mjs";

const linter = new Linter({ configType: "flat" });

function lint(
  source: string,
  filename = "packages/user-interface/src/components/Foo.ts",
): string[] {
  return (
    linter
      .verify(source, browserPlatformConfig, { filename })
      // Een genegeerd bestand levert een melding zonder ruleId ("No matching
      // configuration found"); dat is juist het bewijs dat er geen regel geldt.
      .filter((message) => message.ruleId !== null)
      .map((message) => `${message.ruleId}: ${message.message}`)
  );
}

describe("browserplatform-poort", () => {
  it.each([
    `const r = await fetch("/api/zaken");`,
    `window.fetch("/api/zaken");`,
    `globalThis.fetch("/api/zaken");`,
    `const r = new XMLHttpRequest();`,
  ])("keurt kaal netwerkverkeer af: %s", (source) => {
    const messages = lint(source);
    expect(messages).toHaveLength(1);
    expect(messages[0]).toContain("ApiProvider");
  });

  it.each([
    `localStorage.setItem("token", "x");`,
    `const v = localStorage.getItem("token");`,
    `sessionStorage.setItem("REST_URI", "/api");`,
    `window.localStorage.clear();`,
    `window.sessionStorage.clear();`,
  ])("keurt browseropslag af: %s", (source) => {
    const messages = lint(source);
    expect(messages).toHaveLength(1);
    expect(messages[0]).toContain("no-restricted-properties");
  });

  it("laat de Apollo-link-optie `fetch` met rust", () => {
    expect(lint(`const link = { fetch: aangepasteFetch };`)).toEqual([]);
  });

  it("laat een eslint-disable met reden toe", () => {
    expect(
      lint(
        `// eslint-disable-next-line no-restricted-syntax -- anonieme GET op /public/frontend\nconst r = await fetch("/api/public/frontend");`,
      ),
    ).toEqual([]);
  });

  it.each([
    "packages/user-interface/src/setupTests.ts",
    "packages/user-interface/src/tests/components/Foo.test.tsx",
    "packages/user-interface/src/tests/mock/pages/Foo.mock.tsx",
    "packages/localization/src/mocks/MockWrapper.tsx",
    "packages/e2e/support/keycloak.ts",
  ])("laat testcode het platform stubben: %s", (filename) => {
    expect(
      lint(`globalThis.fetch = vi.fn();\nlocalStorage.clear();`, filename),
    ).toEqual([]);
  });
});
