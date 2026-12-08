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
import { describe, it, expect, vi, afterEach } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import TestProvider, { testPaths as paths } from "../../providers/TestProvider";
import { GetOpenProductActiePrefillDocument } from "@nl-portal/nl-portal-api";
import ProductDecisionsList from "../../components/ProductDecisionList";

const productId = "3f8b4c07-91c5-4f14-9cc4-2d6a6b8a3bda";

describe("ProductDecisionsList", () => {
  const originalLocation = window.location;

  afterEach(() => {
    vi.restoreAllMocks();
    Object.defineProperty(window, "location", {
      value: originalLocation,
      writable: true,
      configurable: true,
    });
  });

  const renderLijst = (result: object) => {
    render(
      <TestProvider
        mocks={[
          {
            request: {
              query: GetOpenProductActiePrefillDocument,
              variables: { productId, naam: "aanvraag" },
            },
            ...result,
          },
        ]}
        routes={[
          {
            path: paths.products,
            children: [
              {
                index: true,
                element: (
                  <ProductDecisionsList
                    loading={false}
                    productId={productId}
                    decisions={[
                      {
                        type: { value: "PREFILL" },
                        action: { value: "aanvraag" },
                        text: { value: "Start aanvraag" },
                      },
                    ]}
                  />
                ),
              },
            ],
          },
        ]}
        initialIndex={0}
        initialEntries={[paths.products]}
      />,
    );
  };

  const prefillResultaat = (formulierUrl: string) => ({
    result: {
      data: {
        getOpenProductActiePrefill: {
          formulierUrl,
          objectId: "a&b 1",
          __typename: "OpenProductActiePrefill",
        },
      },
    },
  });

  const klikStart = async () => {
    await waitFor(() => {
      expect(screen.getByText("Start aanvraag")).toBeVisible();
    });
    fireEvent.click(screen.getByText("Start aanvraag"));
  };

  const mockLocation = () => {
    const location = { href: "https://portaal.example/producten" };
    Object.defineProperty(window, "location", {
      value: location,
      writable: true,
      configurable: true,
    });
    return location;
  };

  it("toont een mislukte prefill aan de gebruiker in plaats van hem in de console te laten verdwijnen (ADR 0028)", async () => {
    renderLijst({ error: new Error("Network error") });

    await klikStart();

    expect(
      await screen.findByText(
        "Er ging iets niet goed, probeer het later opnieuw.",
      ),
    ).toBeVisible();
  });

  it("navigeert naar het formulier met een geencodeerde verwijzing en behoudt de bestaande query", async () => {
    const location = mockLocation();
    renderLijst(prefillResultaat("https://formulier.example/start?a=1"));

    await klikStart();

    await waitFor(() => {
      expect(location.href).toBe(
        "https://formulier.example/start?a=1&initial_data_reference=a%26b+1",
      );
    });
  });

  it("navigeert niet en toont een foutmelding bij een onveilige formulier-URL", async () => {
    const location = mockLocation();
    const consoleError = vi
      .spyOn(console, "error")
      .mockImplementation(() => {});
    renderLijst(prefillResultaat("javascript:alert(1)"));

    await klikStart();

    expect(
      await screen.findByText(
        "Er ging iets niet goed, probeer het later opnieuw.",
      ),
    ).toBeVisible();
    expect(location.href).toBe("https://portaal.example/producten");
    expect(JSON.stringify(consoleError.mock.calls)).not.toContain("javascript");
  });
});
