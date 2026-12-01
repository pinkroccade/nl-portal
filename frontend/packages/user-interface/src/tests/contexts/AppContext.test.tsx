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
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { MockedProvider } from "@apollo/client/testing/react";
import { MockWrapper } from "@nl-portal/nl-portal-localization";
import { AppProvider } from "../../contexts/AppContext";
import RouterContext, {
  RouterContextInterface,
} from "../../contexts/RouterContext";

const featuresResponse = {
  theme: { logo: "", style: "" },
  properties: { custom: "{}", themeClass: "" },
  toggles: { custom: "{}", openProductEnabled: false },
};

const okRespons = () =>
  ({
    ok: true,
    status: 200,
    json: () => Promise.resolve(structuredClone(featuresResponse)),
  }) as unknown as Response;

const routerWaarde = {
  routes: [],
  initNavigationItems: [],
  navigationItems: [],
  updateRoutes: () => {},
  updateNavigationItems: () => {},
} as RouterContextInterface;

const renderAppProvider = () =>
  render(
    <MemoryRouter>
      <MockedProvider mocks={[]}>
        <MockWrapper>
          <RouterContext.Provider value={routerWaarde}>
            <AppProvider>portaalinhoud</AppProvider>
          </RouterContext.Provider>
        </MockWrapper>
      </MockedProvider>
    </MemoryRouter>,
  );

describe("AppProvider bij een mislukte configuratie-ophaling", () => {
  beforeEach(() => {
    vi.spyOn(console, "error").mockImplementation(() => {});
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it("toont een foutscherm met een herhaalmogelijkheid in plaats van een eeuwig skelet", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(() => Promise.reject(new Error("Network error"))),
    );

    renderAppProvider();

    expect(
      await screen.findByRole(
        "heading",
        { name: /portal cannot be loaded/i },
        { timeout: 10_000 },
      ),
    ).toBeInTheDocument();
    expect(
      screen.getByRole("button", { name: /try again/i }),
    ).toBeInTheDocument();
    expect(screen.queryByText("portaalinhoud")).not.toBeInTheDocument();
  }, 20_000);

  it("haalt de configuratie opnieuw op als de gebruiker het opnieuw probeert", async () => {
    // De helper doet drie pogingen per ophaling; alle drie moeten mislukken
    // voordat het foutscherm verschijnt. Daarna slaagt de herhaling.
    let aanroepen = 0;
    const fetchMock = vi.fn(() => {
      aanroepen += 1;
      return aanroepen <= 3
        ? Promise.reject(new Error("Network error"))
        : Promise.resolve(okRespons());
    });
    vi.stubGlobal("fetch", fetchMock);

    renderAppProvider();

    const knop = await screen.findByRole(
      "button",
      { name: /try again/i },
      { timeout: 10_000 },
    );

    fireEvent.click(knop);

    await waitFor(() => {
      expect(screen.getByText("portaalinhoud")).toBeInTheDocument();
    });
  }, 20_000);
});
