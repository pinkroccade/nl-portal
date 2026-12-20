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
import { readFileSync } from "node:fs";
import { join } from "node:path";
import stylelint from "stylelint";
import { describe, expect, it } from "vitest";

// Design tokens (P-07): a *.module.scss may not hardcode colours or sizes for
// which a token exists, because a tenant cannot override a hardcoded value.
const config = JSON.parse(
  readFileSync(join(import.meta.dirname, "..", ".stylelintrc.json"), "utf8"),
);

async function warnings(
  css: string,
  codeFilename = "packages/user-interface/src/Foo.module.scss",
): Promise<string[]> {
  const { results } = await stylelint.lint({
    code: css,
    codeFilename: join(import.meta.dirname, "..", codeFilename),
    config,
  });
  return results.flatMap((r) => r.warnings.map((w) => w.rule));
}

describe("design tokens (stylelint)", () => {
  it("rejects a hardcoded hex colour in a module stylesheet", async () => {
    expect(await warnings(".a {\n  color: #f1f1f1;\n}\n")).toContain(
      "color-no-hex",
    );
  });

  it("allows the hex colours that define the tokens themselves", async () => {
    expect(
      await warnings(
        ":root {\n  --rijkshuisstijl-wit: #fff;\n}\n",
        "packages/app/src/styles/nl-portal-design-tokens.css",
      ),
    ).not.toContain("color-no-hex");
  });

  it.each([
    ".a {\n  gap: 8px;\n}\n",
    ".a {\n  padding-block: 1.5rem;\n}\n",
    ".a {\n  margin: 4px 8px;\n}\n",
    ".a {\n  font-size: 14px;\n}\n",
    ".a {\n  font-weight: 700;\n}\n",
    ".a {\n  border-radius: 4px;\n}\n",
    ".a {\n  background-color: rgb(1 2 3);\n}\n",
    ".a {\n  font-family: Arial, sans-serif;\n}\n",
    ".a {\n  font-family: sans-serif;\n}\n",
  ])("rejects a hardcoded value for a tokenised property: %s", async (css) => {
    expect(await warnings(css)).toContain(
      "declaration-property-value-disallowed-list",
    );
  });

  it.each([
    ".a {\n  gap: var(--denhaag-size-200);\n}\n",
    ".a {\n  padding-block: var(--nlportal-space-block-4xl, 3rem);\n}\n",
    ".a {\n  margin: 0;\n}\n",
    ".a {\n  margin-inline: auto;\n}\n",
    ".a {\n  font-weight: var(--denhaag-font-weight-bold);\n}\n",
    ".a {\n  min-block-size: 44px;\n}\n",
    ".a {\n  font-family: var(--nlportal-font-family-text);\n}\n",
    ".a {\n  font-family: inherit;\n}\n",
  ])("allows a token or a non-tokenised value: %s", async (css) => {
    expect(await warnings(css)).toEqual([]);
  });

  it("keeps rejecting physical text-align everywhere", async () => {
    expect(
      await warnings(".a {\n  text-align: left;\n}\n", "packages/x/y.css"),
    ).toContain("declaration-property-value-disallowed-list");
  });
});
