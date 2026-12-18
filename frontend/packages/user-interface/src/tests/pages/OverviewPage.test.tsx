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
import { afterEach, describe, it, expect, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import {
  MockOverviewPage,
  MockOverviewPageLessTasks,
  MockOverviewPageOntbrekendeBron,
  MockOverviewPagePagination,
} from "../mock/pages/OverviewPage.mock";
import { testPaths as paths } from "../../providers/TestProvider";
import { itIsAccessible } from "../axe";

describe("OverviewPage", () => {
  const openZaak1 = () => screen.getByText("case.OPENZAAK1.title");
  const openZaak2 = () => screen.getByText("case.OPENZAAK2.title");
  const taskFetchError = () =>
    screen.queryByText("There was an error, try again later.");
  const taak1 = () => screen.getByText("OPEN TAAK 1");
  const taak2 = () => screen.getByText("OPEN TAAK 2");
  const taak3 = () => screen.queryByText("OPEN TAAK 3");
  const viewAllTasks = () => screen.queryByText("Bekijk alle taken");
  const viewAllCases = () => screen.queryByText("Bekijk alle zaken (20)");

  it("meldt dat de zaken onvolledig zijn en toont niet dat er geen zaken zijn als een bron ontbreekt", async () => {
    render(MockOverviewPageOntbrekendeBron());

    const melding = await screen.findByRole("status");
    expect(melding).toHaveTextContent("vergunningsysteem");
    expect(melding).toHaveTextContent("Referentienummer: corr-9");
    expect(screen.queryByText("Er zijn geen zaken.")).toBeNull();
  });

  it("should show several active cases", async () => {
    render(MockOverviewPage());

    await waitFor(() => {
      expect(openZaak1()).toBeVisible();
    });

    expect(openZaak1()).toBeVisible();
    expect(screen.getByText("ZAAK-2024-0000001317")).toBeVisible();
    expect(
      screen.getByRole("link", { name: "case.OPENZAAK1.title" }),
    ).toHaveAttribute(
      "href",
      paths.case("6f268986-17c2-4045-9340-94101bfad3ca", "zaken"),
    );

    expect(openZaak2()).toBeVisible();
    expect(screen.getByText("ZAAK-2024-0000001263")).toBeVisible();
    expect(
      screen.getByRole("link", { name: "case.OPENZAAK2.title" }),
    ).toHaveAttribute(
      "href",
      paths.case("009e2451-44b3-4969-91e3-205d8b261fe1", "zaken"),
    );

    expect(taskFetchError()).not.toBeInTheDocument();

    expect(taak1()).toBeVisible();
    expect(taak2()).toBeVisible();
    expect(taak3()).toBeVisible();
    expect(viewAllTasks()).toBeInTheDocument();
    expect(viewAllCases()).not.toBeInTheDocument();
  });

  it("should not show task 3", async () => {
    render(MockOverviewPageLessTasks());

    await waitFor(() => {
      expect(openZaak1()).toBeVisible();
    });

    expect(taak1()).toBeVisible();
    expect(taak2()).toBeVisible();
    expect(taak3()).not.toBeInTheDocument();
  });

  it("should show Bekijk alle zaken(20)", async () => {
    render(MockOverviewPagePagination());

    await waitFor(() => {
      expect(openZaak1()).toBeVisible();
    });

    expect(viewAllTasks()).toBeVisible();
    expect(viewAllCases()).toBeVisible();
  });

  itIsAccessible(
    () => MockOverviewPage(),
    () => screen.findByText("case.OPENZAAK1.title"),
  );

  describe("per module", () => {
    // De fetch uit setupTests die /public/frontend beantwoordt; elke test zet hem terug.
    const echteFetch = globalThis.fetch;

    const stubModules = (
      modules: Record<string, { enabled: boolean; status: string }>,
    ) => {
      vi.stubGlobal(
        "fetch",
        vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
          const respons = await echteFetch(input, init);
          if (!String(input).includes("/public/frontend")) return respons;
          const features = (await respons.json()) as Record<string, unknown>;
          return {
            ok: true,
            status: 200,
            headers: new Headers(),
            json: () => Promise.resolve({ ...features, modules }),
          } as Response;
        }),
      );
    };

    afterEach(() => {
      vi.stubGlobal("fetch", echteFetch);
    });

    it("toont geen taken en geen zaken als hun modules uit staan", async () => {
      stubModules({
        taak: { enabled: false, status: "unknown" },
        zaken: { enabled: false, status: "unknown" },
      });

      render(MockOverviewPage());

      await screen
        .findByText("overviewpage.title", {}, { timeout: 10_000 })
        .catch(() => {});
      await waitFor(() => expect(screen.queryByText("OPEN TAAK 1")).toBeNull());
      expect(screen.queryByText("case.OPENZAAK1.title")).toBeNull();
    });

    it("toont bij degraded de taken met de melding tijdelijk niet beschikbaar", async () => {
      stubModules({
        taak: { enabled: true, status: "degraded" },
        zaken: { enabled: true, status: "up" },
      });

      render(MockOverviewPage());

      expect(
        await screen.findByText("Tijdelijk niet beschikbaar"),
      ).toBeVisible();
      expect(await screen.findByText("OPEN TAAK 1")).toBeVisible();
    });
  });
});
