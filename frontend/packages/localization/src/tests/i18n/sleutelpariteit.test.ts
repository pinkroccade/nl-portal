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
import { describe, expect, it } from "vitest";
import { DEFAULT_LOCALES } from "../../i18n/default-locales";
import { EN_GB_MESSAGES } from "../../i18n/messages/en-gb";
import { NL_NL_MESSAGES } from "../../i18n/messages/nl-nl";

const nl = Object.keys(NL_NL_MESSAGES[DEFAULT_LOCALES.DUTCH]);
const en = Object.keys(EN_GB_MESSAGES[DEFAULT_LOCALES.ENGLISH]);

describe("vertaalsleutels", () => {
  it("heeft in en-gb elke sleutel van nl-nl", () => {
    expect(nl.filter((sleutel) => !en.includes(sleutel))).toEqual([]);
  });

  it("heeft in nl-nl elke sleutel van en-gb", () => {
    expect(en.filter((sleutel) => !nl.includes(sleutel))).toEqual([]);
  });

  it("heeft in beide talen geen lege vertaling", () => {
    const leeg = (messages: Record<string, string>) =>
      Object.entries(messages)
        .filter(([, tekst]) => tekst.trim() === "")
        .map(([sleutel]) => sleutel);

    expect(leeg(NL_NL_MESSAGES[DEFAULT_LOCALES.DUTCH])).toEqual([]);
    expect(leeg(EN_GB_MESSAGES[DEFAULT_LOCALES.ENGLISH])).toEqual([]);
  });
});
