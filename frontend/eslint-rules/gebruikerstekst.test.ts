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
import typescriptParser from "@typescript-eslint/parser";
import { Linter } from "eslint";
import { describe, expect, it } from "vitest";
// @ts-expect-error plain .mjs module without type declarations
import { gebruikerstekstConfig } from "./gebruikerstekst.mjs";

const linter = new Linter({ configType: "flat" });
const config = [
  { languageOptions: { parser: typescriptParser } },
  ...gebruikerstekstConfig,
];

function lint(
  source: string,
  filename = "packages/user-interface/src/components/Foo.tsx",
): string[] {
  return linter
    .verify(source, config, { filename })
    .filter((message) => message.ruleId !== null)
    .map((message) => message.ruleId as string);
}

describe("geen letterlijke gebruikerstekst in JSX", () => {
  it.each([
    `export const A = () => <p>Opslaan</p>;`,
    `export const A = () => <div>Zie <b>ook</b></div>;`,
  ])("keurt een letterlijke tekst af: %s", (source) => {
    expect(lint(source)).toContain("react/jsx-no-literals");
  });

  it("laat tekst via react-intl toe", () => {
    expect(
      lint(`export const A = () => <p><FormattedMessage id="a.b" /></p>;`),
    ).toEqual([]);
  });

  it("laat een letterlijke waarde als expressie toe", () => {
    expect(lint(`export const A = () => <p>{"NL Portal"}</p>;`)).toEqual([]);
  });

  it("laat tests ongemoeid", () => {
    expect(
      lint(
        `export const A = () => <p>Opslaan</p>;`,
        "packages/user-interface/src/tests/components/Foo.tsx",
      ),
    ).toEqual([]);
  });
});
