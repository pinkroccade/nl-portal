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
import { render, screen } from "@testing-library/react";
import { GetOpenProductDocument } from "@nl-portal/nl-portal-api";
import TestProvider, { testPaths as paths } from "../../providers/TestProvider";
import ThemeDetailsPage from "../../pages/ThemeDetailsPage";

describe("ThemeDetailsPage", () => {
  it("is truthy", () => {
    expect(ThemeDetailsPage).toBeTruthy();
  });

  it("toont bij een koppelingsfout de melding met het referentienummer (ADR 0028)", async () => {
    render(
      <TestProvider
        mocks={[
          {
            request: {
              query: GetOpenProductDocument,
              variables: { id: "product-1" },
            },
            result: {
              data: null,
              errors: [
                {
                  message: "bronsysteem niet bereikbaar",
                  extensions: {
                    code: "KOPPELING_FOUT",
                    correlatieId: "9b1d2c3e-0000-4000-8000-000000000712",
                  },
                },
              ],
            },
          },
        ]}
        routes={[{ path: paths.themeDetails(), element: <ThemeDetailsPage /> }]}
        initialIndex={0}
        initialEntries={[
          paths.themeDetails("parkeren", "parkeervergunning", "product-1"),
        ]}
      />,
    );

    expect(
      await screen.findByText("9b1d2c3e-0000-4000-8000-000000000712"),
    ).toBeVisible();
    expect(
      screen.getByText(
        "Het bronsysteem is tijdelijk niet bereikbaar. Probeer het later opnieuw.",
      ),
    ).toBeVisible();
  });
});
