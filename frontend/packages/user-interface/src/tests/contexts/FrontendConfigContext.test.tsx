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
import { IntlProvider } from "react-intl";
import { MockWrapper } from "@nl-portal/nl-portal-localization";
import { FrontendConfigProvider } from "../../contexts/FrontendConfigContext";
import { LoginKop } from "../../components/LoginKader";

const featuresResponse = {
  theme: { logo: "https://gemeente-a.nl/logo.svg", style: ".a{color:red}" },
  properties: { themeClass: "gemeente-a" },
  toggles: { openProductEnabled: false },
};

const okRespons = () =>
  ({
    ok: true,
    status: 200,
    json: () => Promise.resolve(structuredClone(featuresResponse)),
  }) as unknown as Response;

const renderProvider = (kind: React.ReactNode = "portaalinhoud") =>
  render(
    <MockWrapper>
      <FrontendConfigProvider restUri="/api">{kind}</FrontendConfigProvider>
    </MockWrapper>,
  );

describe("FrontendConfigProvider", () => {
  beforeEach(() => {
    vi.spyOn(console, "error").mockImplementation(() => {});
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
    document.getElementById("nl-portal-frontend-theme")?.remove();
    document.documentElement.classList.remove("gemeente-a");
  });

  it("past het tenantthema toe en toont de logo van de tenant in de inlogkop, vóór er een sessie is", async () => {
    const fetchMock = vi.fn(() => Promise.resolve(okRespons()));
    vi.stubGlobal("fetch", fetchMock);

    renderProvider(
      <IntlProvider locale="nl" messages={{ "app.appName": "Portaal" }}>
        <LoginKop logo={<img src="standaard.svg" alt="standaard" />} />
      </IntlProvider>,
    );

    await waitFor(() => {
      expect(document.querySelector("header img")?.getAttribute("src")).toBe(
        "https://gemeente-a.nl/logo.svg",
      );
    });
    expect(
      document.getElementById("nl-portal-frontend-theme")?.textContent,
    ).toBe(".a{color:red}");
    expect(document.documentElement).toHaveClass("gemeente-a");
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("toont een foutscherm met een herhaalmogelijkheid in plaats van een eeuwig skelet", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(() => Promise.reject(new Error("Network error"))),
    );

    renderProvider();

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

  it("kondigt het foutscherm aan als melding zodat een schermlezer het hoort", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(() => Promise.reject(new Error("Network error"))),
    );

    renderProvider();

    const melding = await screen.findByRole("alert", {}, { timeout: 10_000 });
    expect(melding).toHaveTextContent(/portal cannot be loaded/i);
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

    renderProvider();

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
