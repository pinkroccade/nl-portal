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
import type { IntlShape } from "react-intl";
import { zakenMeerLink, zakenVoorbeeldLink } from "../../utils/zaken-meer-link";

const intl = {
  formatMessage: ({ id }: { id: string }, values?: { total?: number }) =>
    values?.total === undefined ? id : `${id}:${values.total}`,
} as unknown as IntlShape;

describe("zakenMeerLink", () => {
  it("toont het totaal bij een volledige lijst met meer dan het voorbeeld", () => {
    expect(zakenMeerLink(intl, 47, 4, false)).toBe("casesList.viewAll:47");
  });

  it("toont geen getal bij een onvolledige lijst", () => {
    expect(zakenMeerLink(intl, 47, 4, true)).toBe(
      "casesList.viewAllZonderAantal",
    );
  });

  it("toont niets als het voorbeeld alles bevat of het totaal onbekend is", () => {
    expect(zakenMeerLink(intl, 4, 4, false)).toBeUndefined();
    expect(zakenMeerLink(intl, 4, 4, true)).toBeUndefined();
    expect(zakenMeerLink(intl, undefined, 4, false)).toBeUndefined();
  });
});

describe("zakenVoorbeeldLink", () => {
  it("verwijst naar alle zaken zodra het voorbeeld vol is", () => {
    expect(zakenVoorbeeldLink(intl, 4, 4)).toBe(
      "casesList.viewAllZonderAantal",
    );
  });

  it("toont niets zolang het voorbeeld niet vol is", () => {
    expect(zakenVoorbeeldLink(intl, 3, 4)).toBeUndefined();
  });
});
