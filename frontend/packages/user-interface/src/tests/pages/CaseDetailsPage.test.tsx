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
import { describe, it, expect, beforeAll, vi, afterEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import {
  MockCaseDetailsPage,
  MockCaseDetailsPageUitAndereBron,
  MockCaseDetailsPageWithFailingContactMoments,
  MockCaseDetailsPageWithoutContactMoments,
  MockCaseDetailsPageWithoutDocuments,
} from "../mock/pages/CaseDetailsPage.mock.tsx";
import { itIsAccessible } from "../axe";

describe("CaseDetailsPage", () => {
  const laadindicatoren = () => screen.queryAllByLabelText("Aan het laden");

  // Eerst wachten tot de laadindicatoren er zijn, dan tot ze weg zijn. waitForElementToBeRemoved gooit als ze al weg zijn voor de
  // eerste controle; een waitFor op "geen laadindicatoren" kent die race niet (#562).
  const skeletonVerdwenen = async () => {
    await waitFor(() => expect(laadindicatoren()).not.toHaveLength(0));
    await waitFor(() => expect(laadindicatoren()).toHaveLength(0));
  };

  beforeAll(() => {
    Object.defineProperty(window, "matchMedia", {
      writable: true,
      value: vitest.fn().mockImplementation((query) => ({
        matches: false,
        media: query,
        onchange: null,
        addListener: vitest.fn(), // Deprecated
        removeListener: vitest.fn(), // Deprecated
        addEventListener: vitest.fn(),
        removeEventListener: vitest.fn(),
        dispatchEvent: vitest.fn(),
      })),
    });
  });

  it("should render with all elements present", async () => {
    render(MockCaseDetailsPage());

    await skeletonVerdwenen();

    expect(screen.getByText("Certificaat WWJB")).toBeVisible();
    expect(screen.getByText("Bezwaarschrift")).toBeVisible();
    expect(screen.getByText("ZAAK-2023-0000007947")).toBeVisible();
    expect(screen.getByText("Betaalgeschiedenis 2")).toBeVisible();
    expect(screen.getByText("Kamillestraat 22")).toBeVisible();
    expect(screen.getByText("Dit is een sms")).toBeVisible();
    expect(screen.queryByText("Eerdere contactmomenten")).toBeVisible();
  });

  it("toont de bron van de zaak als veld, met het inwonerlabel", async () => {
    render(MockCaseDetailsPage());

    await skeletonVerdwenen();

    expect(screen.getByText("Afkomstig uit")).toBeVisible();
    expect(screen.getByText("zaaksysteem")).toBeVisible();
  });

  it("vraagt een zaak uit een andere bron op met de bron uit de route en toont haar label", async () => {
    render(MockCaseDetailsPageUitAndereBron());

    expect(await screen.findByText("vergunningsysteem")).toBeVisible();
    expect(screen.getByText("ZAAK-2023-0000007947")).toBeVisible();
  });

  it("should render without any documents present and show message that no documents are present", async () => {
    render(MockCaseDetailsPageWithoutDocuments());

    await skeletonVerdwenen();

    expect(screen.queryByText("Certificaat WWJB")).toBeNull();
    expect(
      screen.queryByText("Er zijn geen documenten beschikbaar."),
    ).toBeVisible();
    expect(screen.queryByText("Eerdere contactmomenten")).toBeVisible();
  });

  it("should render without any contactmoments present and not show header contactmoments", async () => {
    render(MockCaseDetailsPageWithoutContactMoments());

    await skeletonVerdwenen();

    expect(screen.getByText("Documenten"));
    expect(screen.getByText("Certificaat WWJB")).toBeVisible();
    expect(screen.queryByText("Eerdere contactmomenten")).toBeNull();
  });

  describe("when fetching contact moments fails", () => {
    it("toont de fout op het scherm (ADR 0028)", async () => {
      render(MockCaseDetailsPageWithFailingContactMoments());

      await skeletonVerdwenen();

      expect(
        await screen.findByRole("alert", {}, { timeout: 10_000 }),
      ).toHaveTextContent(/contactmomenten konden niet worden opgehaald/i);
      expect(screen.getByText("Certificaat WWJB")).toBeVisible();
    });
  });

  describe("per module van Open Klant", () => {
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
            json: () =>
              Promise.resolve({
                ...features,
                modules: {
                  ...(features.modules as Record<string, unknown>),
                  ...modules,
                },
              }),
          } as Response;
        }),
      );
    };

    afterEach(() => {
      vi.stubGlobal("fetch", echteFetch);
    });

    it("toont geen contactmomenten en geen fout als de module uit staat", async () => {
      stubModules({ openklant: { enabled: false, status: "unknown" } });

      render(MockCaseDetailsPage());

      await skeletonVerdwenen();

      expect(screen.getByText("Certificaat WWJB")).toBeVisible();
      expect(screen.queryByText("Eerdere contactmomenten")).toBeNull();
      expect(screen.queryByText("Dit is een sms")).toBeNull();
      expect(screen.queryByRole("alert")).toBeNull();
      expect(screen.queryByText("Tijdelijk niet beschikbaar")).toBeNull();
    });

    it("toont bij degraded de melding tijdelijk niet beschikbaar, nooit stil weggelaten", async () => {
      stubModules({ openklant: { enabled: true, status: "degraded" } });

      render(MockCaseDetailsPage());

      await skeletonVerdwenen();

      const melding = await screen.findByText("Tijdelijk niet beschikbaar");

      expect(melding.closest("[role=status]")).not.toBeNull();
    });
  });

  itIsAccessible(() => MockCaseDetailsPage(), skeletonVerdwenen);
});
