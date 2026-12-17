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
import { describe, it, expect } from "vitest";
import {
  MockCasesPage,
  MockCasesPageMeerdereBronnen,
  MockCasesPageOnvolledig,
  MockCasesPageAlleenOntbrekend,
} from "../mock/pages/CasesPage.mock";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { testPaths as paths } from "../../providers/TestProvider";
import { itIsAccessible } from "../axe";

describe("The CasesPage", () => {
  const tabLopendeZaken = () =>
    screen.getByRole("tab", { name: "Lopende zaken" });
  const tabAfgerondeZaken = () =>
    screen.getByRole("tab", { name: "Afgeronde zaken" });
  const openZaak1 = () => screen.getAllByText("case.OPENZAAK1.title")[0];
  const openZaak2 = () => screen.getAllByText("case.OPENZAAK2.title")[0];
  const geslotenZaak1 = () =>
    screen.getAllByText("case.GESLOTENZAAK1.title")[0];
  const geslotenZaak2 = () =>
    screen.getAllByText("case.GESLOTENZAAK2.title")[0];

  it("should render several active cases", async () => {
    render(MockCasesPage());

    await waitFor(() => {
      expect(openZaak1()).toBeVisible();
    });

    expect(tabLopendeZaken().getAttribute("aria-selected")).toBe("true");
    expect(tabAfgerondeZaken().getAttribute("aria-selected")).toBe("false");

    expect(openZaak1()).toBeVisible();
    expect(
      screen.getByRole("link", { name: "case.OPENZAAK1.title" }),
    ).toHaveAttribute(
      "href",
      paths.case("6f268986-17c2-4045-9340-94101bfad3ca", "zaken"),
    );

    expect(openZaak2()).toBeVisible();
    expect(
      screen.getByRole("link", { name: "case.OPENZAAK2.title" }),
    ).toHaveAttribute(
      "href",
      paths.case("009e2451-44b3-4969-91e3-205d8b261fe1", "zaken"),
    );
  });

  it("should allow me to go to the overview of closed cases", async () => {
    render(MockCasesPage());

    await waitFor(() => {
      expect(openZaak1()).toBeVisible();
    });

    fireEvent.click(tabAfgerondeZaken());

    await waitFor(() => {
      expect(geslotenZaak1()).toBeVisible();
    });

    expect(tabLopendeZaken().getAttribute("aria-selected")).toBe("false");
    expect(tabAfgerondeZaken().getAttribute("aria-selected")).toBe("true");

    expect(geslotenZaak1()).toBeVisible();
    expect(
      screen.getByRole("link", { name: "case.GESLOTENZAAK1.title" }),
    ).toHaveAttribute(
      "href",
      paths.case("0c6c5300-fd08-4fae-977d-c85a2c7535e8", "zaken"),
    );
    expect(geslotenZaak2()).toBeVisible();
    expect(
      screen.getByRole("link", { name: "case.GESLOTENZAAK2.title" }),
    ).toHaveAttribute(
      "href",
      paths.case("e7c34f50-1d2e-4269-8eef-18da509358f4", "zaken"),
    );
  });

  it("toont zaken uit meer bronnen met een link die de bron bevat", async () => {
    render(MockCasesPageMeerdereBronnen());

    expect(
      await screen.findByRole("link", { name: "case.OPENZAAK1.title" }),
    ).toHaveAttribute(
      "href",
      paths.case("6f268986-17c2-4045-9340-94101bfad3ca", "zaken"),
    );
    expect(
      screen.getByRole("link", { name: "case.VERGUNNING.title" }),
    ).toHaveAttribute(
      "href",
      paths.case("6f268986-17c2-4045-9340-94101bfad3ca", "vergunningen"),
    );
    expect(screen.queryByRole("status")).toBeNull();
  });

  it("meldt aan de inwoner dat de lijst onvolledig is als een bron ontbreekt, met het referentienummer", async () => {
    render(MockCasesPageOnvolledig());

    const melding = await screen.findByRole("status");
    expect(melding).toHaveTextContent("Uw overzicht is mogelijk niet volledig");
    expect(melding).toHaveTextContent("vergunningsysteem");
    expect(melding).toHaveTextContent("Referentienummer: corr-1234");
    // De zaken van de bron die wel antwoordde blijven staan.
    expect(
      screen.getByRole("link", { name: "case.OPENZAAK1.title" }),
    ).toBeVisible();
    // De reden is voor diagnose en wordt de inwoner niet getoond.
    expect(melding).not.toHaveTextContent("NIET_BEREIKBAAR");
  });

  it("toont bij een lege lijst met een falende bron nooit dat er geen zaken zijn", async () => {
    render(MockCasesPageAlleenOntbrekend());

    const melding = await screen.findByRole("status");
    expect(melding).toHaveTextContent("Uw overzicht is mogelijk niet volledig");
    expect(screen.queryByText("Er zijn geen zaken.")).toBeNull();
    expect(
      screen.getByRole("button", { name: "Opnieuw proberen" }),
    ).toBeVisible();
  });

  itIsAccessible(
    () => MockCasesPageOnvolledig(),
    () => screen.findByRole("status"),
  );

  itIsAccessible(
    () => MockCasesPage(),
    () => screen.findAllByText("case.OPENZAAK1.title"),
  );
});
