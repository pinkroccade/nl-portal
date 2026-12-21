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
import { corrigeerLlmsTxt, controleerDescribedby } from "./llmstxt-links";

describe("corrigeerLlmsTxt", () => {
  const bron = [
    '# NL Portal <span class="edition-tag">pink edition</span>',
    "",
    "- [Zonder base](/hosting/kubernetes.md)",
    "- [Met base](/nl-portal/architectuur.md): omschrijving met [x](/y) erin",
    "- [Extern](https://example.org/a.md)",
    "- [Relatief](./a.md)",
  ].join("\n");

  it("zet het voorvoegsel op base-loze links en laat externe en al gecorrigeerde links staan", () => {
    const uit = corrigeerLlmsTxt(bron, "/nl-portal/");
    expect(uit).toContain("[Zonder base](/nl-portal/hosting/kubernetes.md)");
    expect(uit).toContain("[Met base](/nl-portal/architectuur.md)");
    expect(uit).not.toContain("/nl-portal/nl-portal/");
    expect(uit).toContain("(https://example.org/a.md)");
    expect(uit).toContain("(./a.md)");
  });

  it("is idempotent", () => {
    const een = corrigeerLlmsTxt(bron, "/nl-portal/");
    expect(corrigeerLlmsTxt(een, "/nl-portal/")).toBe(een);
  });

  it("haalt HTML uit de titel", () => {
    expect(corrigeerLlmsTxt(bron, "/").split("\n")[0]).toBe("# NL Portal pink edition");
  });

  it("verandert de links niet zonder base", () => {
    const zonder = corrigeerLlmsTxt(bron, "/");
    expect(zonder).toContain("[Zonder base](/hosting/kubernetes.md)");
    expect(zonder).toContain("[Met base](/nl-portal/architectuur.md)");
  });
});

describe("controleerDescribedby", () => {
  const html = (href: string) => `<head><link href="${href}" rel="describedby"></head>`;

  it("accepteert een describedby-link naar llms.txt onder de base", () => {
    expect(() => controleerDescribedby(html("/nl-portal/llms.txt"), "/nl-portal/")).not.toThrow();
    expect(() => controleerDescribedby(html("/llms.txt"), "/")).not.toThrow();
  });

  it("accepteert ook de volgorde rel-voor-href en een type-attribuut", () => {
    const tekst = '<link rel="describedby" type="text/plain" href="/llms.txt">';
    expect(() => controleerDescribedby(tekst, "/")).not.toThrow();
  });

  it("faalt als de link ontbreekt", () => {
    expect(() => controleerDescribedby("<head></head>", "/")).toThrow(/describedby/);
  });

  it("faalt als de link de base mist", () => {
    expect(() => controleerDescribedby(html("/llms.txt"), "/nl-portal/")).toThrow(/describedby/);
  });
});

describe("controleerDescribedby, precies één", () => {
  it("faalt bij een dubbele describedby-link", () => {
    const dubbel = '<link rel="describedby" type="text/plain" href="/llms.txt"><link href="/llms.txt" rel="describedby">';
    expect(() => controleerDescribedby(dubbel, "/")).toThrow(/precies één/);
  });
});
