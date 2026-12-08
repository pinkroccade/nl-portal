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
import {
  FrontendConfigProvider,
  useFrontendConfig,
  VERVERS_DIRECT_MINIMUM_MS,
  VERVERS_INTERVAL_MS,
} from "../../contexts/FrontendConfigContext";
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

  describe("verversen met If-None-Match", () => {
    const metModules = (openklant: boolean) => ({
      ...featuresResponse,
      modules: { openklant: { enabled: openklant, status: "up" } },
    });

    const antwoord = (body: unknown, etag: string) =>
      ({
        ok: true,
        status: 200,
        headers: new Headers({ ETag: etag }),
        json: () => Promise.resolve(structuredClone(body)),
      }) as unknown as Response;

    const nietGewijzigd = () =>
      ({
        ok: false,
        status: 304,
        headers: new Headers(),
      }) as unknown as Response;

    const Verbruiker = () => {
      const { features, markeerModuleUit } = useFrontendConfig();

      return (
        <>
          <span data-testid="openklant">
            {String(features?.modules?.openklant?.enabled)}
          </span>
          <button onClick={() => markeerModuleUit("openklant")}>markeer</button>
        </>
      );
    };

    const ifNoneMatch = (
      fetchMock: ReturnType<typeof vi.fn>,
      aanroep: number,
    ) =>
      (fetchMock.mock.calls[aanroep] as [string, RequestInit | undefined])[1]
        ?.headers;

    beforeEach(() => {
      vi.useFakeTimers({ toFake: ["Date"] });
    });

    afterEach(() => {
      vi.useRealTimers();
    });

    it("haalt bij terugkeer naar het tabblad hooguit eens per minuut opnieuw op, met de ETag", async () => {
      const fetchMock = vi.fn(() =>
        Promise.resolve(antwoord(metModules(true), '"v1"')),
      );
      vi.stubGlobal("fetch", fetchMock);
      renderProvider(<Verbruiker />);
      await screen.findByTestId("openklant");
      expect(fetchMock).toHaveBeenCalledTimes(1);

      const terugkeer = () =>
        document.dispatchEvent(new Event("visibilitychange"));

      terugkeer();
      expect(fetchMock).toHaveBeenCalledTimes(1);

      vi.setSystemTime(Date.now() + VERVERS_INTERVAL_MS + 1);
      terugkeer();
      await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
      expect(ifNoneMatch(fetchMock, 1)).toEqual({
        "If-None-Match": '"v1"',
        "X-NLP-Achtergrond": "1",
      });

      terugkeer();
      expect(fetchMock).toHaveBeenCalledTimes(2);
    });

    it("laat de state staan bij een 304 en bij een mislukte verversing", async () => {
      const fetchMock = vi
        .fn()
        .mockResolvedValueOnce(antwoord(metModules(true), '"v1"'))
        .mockResolvedValueOnce(nietGewijzigd())
        .mockRejectedValueOnce(new Error("Network error"));
      vi.stubGlobal("fetch", fetchMock);
      renderProvider(<Verbruiker />);
      await screen.findByTestId("openklant");

      for (const verwacht of [2, 3]) {
        vi.setSystemTime(Date.now() + VERVERS_INTERVAL_MS + 1);
        document.dispatchEvent(new Event("visibilitychange"));
        await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(verwacht));
      }

      expect(screen.getByTestId("openklant")).toHaveTextContent("true");
    });

    it("vervangt de state als de backend een gewijzigd antwoord geeft", async () => {
      const fetchMock = vi
        .fn()
        .mockResolvedValueOnce(antwoord(metModules(true), '"v1"'))
        .mockResolvedValueOnce(antwoord(metModules(false), '"v2"'));
      vi.stubGlobal("fetch", fetchMock);
      renderProvider(<Verbruiker />);
      await screen.findByTestId("openklant");

      vi.setSystemTime(Date.now() + VERVERS_INTERVAL_MS + 1);
      document.dispatchEvent(new Event("visibilitychange"));

      await waitFor(() =>
        expect(screen.getByTestId("openklant")).toHaveTextContent("false"),
      );
    });

    it("markeert een module direct als uit en haalt de configuratie opnieuw op, ook binnen de minuut", async () => {
      const fetchMock = vi
        .fn()
        .mockResolvedValueOnce(antwoord(metModules(true), '"v1"'))
        .mockResolvedValueOnce(nietGewijzigd());
      vi.stubGlobal("fetch", fetchMock);
      renderProvider(<Verbruiker />);
      await screen.findByTestId("openklant");

      fireEvent.click(screen.getByRole("button", { name: "markeer" }));

      expect(screen.getByTestId("openklant")).toHaveTextContent("false");
      await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
      expect(ifNoneMatch(fetchMock, 1)).toEqual({
        "If-None-Match": '"v1"',
        "X-NLP-Achtergrond": "1",
      });
      // Een 304 vervangt de state niet: de module blijft uit.
      expect(screen.getByTestId("openklant")).toHaveTextContent("false");
    });

    it("overspoelt de backend niet bij een storing: direct verversen kan hooguit eens per paar seconden", async () => {
      const fetchMock = vi.fn(() => Promise.resolve(nietGewijzigd()));
      fetchMock.mockResolvedValueOnce(antwoord(metModules(true), '"v1"'));
      vi.stubGlobal("fetch", fetchMock);
      renderProvider(<Verbruiker />);
      await screen.findByTestId("openklant");

      fireEvent.click(screen.getByRole("button", { name: "markeer" }));
      await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
      fireEvent.click(screen.getByRole("button", { name: "markeer" }));
      expect(fetchMock).toHaveBeenCalledTimes(2);

      vi.setSystemTime(Date.now() + VERVERS_DIRECT_MINIMUM_MS + 1);
      fireEvent.click(screen.getByRole("button", { name: "markeer" }));
      await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(3));
    });
  });
});
