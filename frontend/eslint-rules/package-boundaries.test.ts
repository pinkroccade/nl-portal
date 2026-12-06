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
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { ESLint, Linter } from "eslint";
import typescriptParser from "@typescript-eslint/parser";
import { afterAll, describe, expect, it } from "vitest";
// @ts-expect-error plain .mjs module without type declarations
import { packageBoundariesConfig } from "./package-boundaries.mjs";

const linter = new Linter({ configType: "flat" });

function lint(source: string, filename = "packages/app/src/App.js"): string[] {
  return linter
    .verify(source, packageBoundariesConfig, { filename })
    .map((message) => `${message.ruleId}: ${message.message}`);
}

describe("package boundaries (import/no-internal-modules)", () => {
  it("allows the public entry point of a package", () => {
    expect(lint(`import "@nl-portal/nl-portal-authentication";`)).toEqual([]);
  });

  it("allows the declared index.css subpath of user-interface", () => {
    expect(
      lint(`import "@nl-portal/nl-portal-user-interface/index.css";`),
    ).toEqual([]);
  });

  it("allows the declared index.css subpath of authentication", () => {
    expect(
      lint(`import "@nl-portal/nl-portal-authentication/index.css";`),
    ).toEqual([]);
  });

  it.each([
    "@nl-portal/nl-portal-user-interface/src/components/Foo",
    "@nl-portal/nl-portal-user-interface/other.css",
    "@nl-portal/nl-portal-user-interface/dist/index.css",
    "@nl-portal/nl-portal-authentication/dist/index.css",
    "@nl-portal/nl-portal-authentication/src/internal",
    "@nl-portal/nl-portal-api/dist/index.js",
  ])("rejects the internal import %s", (specifier) => {
    const messages = lint(`import "${specifier}";`);
    expect(messages).toHaveLength(1);
    expect(messages[0]).toContain("import/no-internal-modules");
  });
});

const UI = "@nl-portal/nl-portal-user-interface";
const API = "@nl-portal/nl-portal-api";
const AUTH = "@nl-portal/nl-portal-authentication";
const L10N = "@nl-portal/nl-portal-localization";

function restrictedImportReported(source: string, filename: string): boolean {
  return lint(source, filename).some((m) =>
    m.includes("no-restricted-imports"),
  );
}

describe("package direction (no-restricted-imports)", () => {
  it.each([
    ["packages/app/src/index.ts", UI],
    ["packages/app/src/index.ts", API],
    ["packages/app/src/index.ts", AUTH],
    ["packages/app/src/index.ts", L10N],
    ["packages/user-interface/src/Foo.ts", API],
    ["packages/user-interface/src/Foo.ts", AUTH],
    ["packages/user-interface/src/Foo.ts", L10N],
    ["packages/api/src/Foo.ts", AUTH],
  ])("allows %s to import %s", (filename, target) => {
    expect(restrictedImportReported(`import "${target}";`, filename)).toBe(
      false,
    );
  });

  it.each([
    ["packages/api/src/Foo.ts", UI],
    ["packages/authentication/src/Foo.ts", UI],
    ["packages/authentication/src/Foo.ts", API],
    ["packages/localization/src/Foo.ts", UI],
    ["packages/localization/src/Foo.ts", AUTH],
    ["packages/user-interface/src/Foo.ts", "nl-portal-app"],
    ["packages/api/src/Foo.ts", "nl-portal-app"],
  ])("rejects %s importing %s (reversed layering)", (filename, target) => {
    expect(restrictedImportReported(`import "${target}";`, filename)).toBe(
      true,
    );
  });

  it("rejects a reversed import of the public subpath too", () => {
    expect(
      restrictedImportReported(
        `import "${UI}/index.css";`,
        "packages/api/src/Foo.ts",
      ),
    ).toBe(true);
  });

  it("lets a package import itself", () => {
    expect(
      restrictedImportReported(
        `import "${UI}";`,
        "packages/user-interface/src/Foo.ts",
      ),
    ).toBe(false);
  });
});

describe("import cycles (import/no-cycle)", () => {
  const root = mkdtempSync(join(tmpdir(), "no-cycle-"));
  afterAll(() => rmSync(root, { recursive: true, force: true }));

  // De TypeScript-parser staat in de echte config (eslint.config.mjs); hier
  // zetten we hem er zelf voor, zodat de test de resolverinstellingen van
  // packageBoundariesConfig toetst zoals ze in de echte config draaien.
  const typescriptConfig = {
    files: ["**/*.ts", "**/*.tsx"],
    languageOptions: { parser: typescriptParser },
  };

  async function lintFiles(files: Record<string, string>) {
    rmSync(join(root, "packages"), { recursive: true, force: true });
    for (const [name, content] of Object.entries(files)) {
      const path = join(root, "packages", name);
      mkdirSync(dirname(path), { recursive: true });
      writeFileSync(path, content);
    }
    const eslint = new ESLint({
      cwd: root,
      overrideConfigFile: true,
      overrideConfig: [typescriptConfig, ...packageBoundariesConfig],
    });
    const results = await eslint.lintFiles(["packages/**/*.{js,ts,tsx}"]);
    return results.flatMap((r) => r.messages.map((m) => m.ruleId));
  }

  it("rejects two modules that import each other", async () => {
    const ruleIds = await lintFiles({
      "app/src/a.js": "import { b } from './b.js';\nexport const a = b;\n",
      "app/src/b.js": "import { a } from './a.js';\nexport const b = a;\n",
    });
    expect(ruleIds).toContain("import/no-cycle");
  });

  it("rejects a TypeScript cycle with extensionless imports", async () => {
    const ruleIds = await lintFiles({
      "app/src/a.ts": "import { b } from './b';\nexport const a = b;\n",
      "app/src/b.ts": "import { a } from './a';\nexport const b = a;\n",
    });
    expect(ruleIds).toContain("import/no-cycle");
  });

  it("rejects a TSX cycle with extensionless imports", async () => {
    const ruleIds = await lintFiles({
      "app/src/A.tsx": "import { B } from './B';\nexport const A = B;\n",
      "app/src/B.tsx": "import { A } from './A';\nexport const B = A;\n",
    });
    expect(ruleIds).toContain("import/no-cycle");
  });

  it("rejects a cycle that runs through an index file", async () => {
    const ruleIds = await lintFiles({
      "app/src/x/index.ts": "export * from './y';\n",
      "app/src/x/y.ts": "import { x } from '.';\nexport const y = x;\n",
    });
    expect(ruleIds).toContain("import/no-cycle");
  });

  it("allows TypeScript modules without a cycle", async () => {
    const ruleIds = await lintFiles({
      "app/src/e.ts": "import { f } from './f';\nexport const e = f;\n",
      "app/src/f.ts": "export const f = 1;\n",
    });
    expect(ruleIds).not.toContain("import/no-cycle");
  });

  it("allows modules without a cycle", async () => {
    const ruleIds = await lintFiles({
      "app/src/c.js": "import { d } from './d.js';\nexport const c = d;\n",
      "app/src/d.js": "export const d = 1;\n",
    });
    expect(ruleIds).not.toContain("import/no-cycle");
  });
});
