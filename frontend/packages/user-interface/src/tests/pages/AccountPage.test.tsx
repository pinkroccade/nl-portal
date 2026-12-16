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
import { describe, it, expect, beforeAll } from "vitest";
import { render, screen, waitFor, within } from "@testing-library/react";
import { GetBedrijfDocument } from "@nl-portal/nl-portal-api";
import { MockAccountPage } from "../mock/pages/AccountPage.mock";
import { itIsAccessible } from "../axe";
import { getPersoon, getPersoonFout } from "../mock/data/persoon.mock";
import {
  getUserDigitaleAdressen,
  getUserDigitaleAdressenFout,
} from "../mock/data/userDigitaleAdressen.mock";

describe("AccountPage", () => {
  beforeAll(() => {
    window.scrollTo = vi.fn();

    if (!HTMLDialogElement.prototype.showModal) {
      HTMLDialogElement.prototype.showModal = function () {};
    }
    if (!HTMLDialogElement.prototype.close) {
      HTMLDialogElement.prototype.close = function () {};
    }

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

  it("should render with all elements present and show double nationality correctly", async () => {
    render(MockAccountPage());

    await waitFor(() => {
      expect(
        screen.getByTestId("persoonsgegevens-firstname"),
      ).toHaveTextContent("Sierra");
    });

    expect(
      screen.getByTestId("persoonsgegevens-nationality"),
    ).toHaveTextContent("Nederlandse, Portugees");
    expect(screen.getByTestId("persoonsgegevens-lastname")).toHaveTextContent(
      "de Kooyman - van der Maassen",
    );
    expect(screen.getByTestId("persoonsgegevens-gender")).toHaveTextContent(
      "vrouw",
    );
    expect(screen.getByTestId("persoonsgegevens-bsn")).toHaveTextContent(
      "999991954",
    );
    expect(screen.getByTestId("persoonsgegevens-birthdate")).toHaveTextContent(
      "3 maart 2003",
    );
    expect(screen.getByTestId("persoonsgegevens-country")).toHaveTextContent(
      "Nederland",
    );
    expect(screen.getByTestId("persoonsgegevens-street")).toHaveTextContent(
      "Leyweg 61e",
    );
    expect(screen.getByTestId("persoonsgegevens-postcode")).toHaveTextContent(
      "2545CC 's-Gravenhage",
    );
  });

  describe("fouten per blok", () => {
    const ALGEMEEN = "Het is niet gelukt om alle gegevens op te halen";
    const bedrijfFout = (code: string, correlatieId: string) => ({
      request: { query: GetBedrijfDocument, variables: {} },
      result: {
        data: null,
        errors: [{ message: "fout", extensions: { code, correlatieId } }],
      },
    });
    // Het blok is de ouder van zijn kop: de melding staat bij het gegeven waar hij bij hoort.
    const blok = async (naam: string) =>
      within(
        (await screen.findByRole("heading", { name: naam })).parentElement!,
      );

    it("toont een persoonsfout bij de persoonsgegevens met het referentienummer en laat de contactgegevens staan", async () => {
      render(
        MockAccountPage({
          mocks: [
            getPersoonFout("KOPPELING_FOUT", "brp-1234"),
            getUserDigitaleAdressen,
          ],
        }),
      );

      const persoon = await blok("Persoonsgegevens");
      expect(
        await persoon.findByText(
          /Het bronsysteem is tijdelijk niet bereikbaar/,
        ),
      ).toBeVisible();
      expect(persoon.getByText("brp-1234", { selector: "code" })).toBeVisible();
      expect(
        await (await blok("Contactgegevens")).findByText("test2@test.nl"),
      ).toBeVisible();
      expect(screen.queryByText(new RegExp(ALGEMEEN))).not.toBeInTheDocument();
    });

    it("toont een contactfout bij de contactgegevens en laat de persoonsgegevens staan", async () => {
      render(
        MockAccountPage({
          mocks: [
            getPersoon,
            getUserDigitaleAdressenFout("KOPPELING_FOUT", "ok-5678"),
          ],
        }),
      );

      const contact = await blok("Contactgegevens");
      expect(
        await contact.findByText(
          /Het bronsysteem is tijdelijk niet bereikbaar/,
        ),
      ).toBeVisible();
      expect(contact.getByText("ok-5678", { selector: "code" })).toBeVisible();
      expect(
        await screen.findByTestId("persoonsgegevens-firstname"),
      ).toHaveTextContent("Sierra");
      expect(screen.queryByText(new RegExp(ALGEMEEN))).not.toBeInTheDocument();
    });

    it("toont een bedrijfsfout bij de bedrijfsgegevens", async () => {
      render(
        MockAccountPage({
          bedrijf: true,
          mocks: [
            bedrijfFout("KOPPELING_FOUT", "kvk-9012"),
            getUserDigitaleAdressen,
          ],
        }),
      );

      const bedrijf = await blok("Bedrijfsgegevens");
      expect(
        await bedrijf.findByText(
          /Het bronsysteem is tijdelijk niet bereikbaar/,
        ),
      ).toBeVisible();
      expect(bedrijf.getByText("kvk-9012", { selector: "code" })).toBeVisible();
      expect(screen.queryByText(new RegExp(ALGEMEEN))).not.toBeInTheDocument();
    });

    it("zegt bij een module die niet beschikbaar is dat het onderdeel niet bij de gemeente hoort", async () => {
      render(
        MockAccountPage({
          mocks: [
            getPersoon,
            getUserDigitaleAdressenFout("MODULE_NOT_AVAILABLE"),
          ],
        }),
      );

      expect(
        await (
          await blok("Contactgegevens")
        ).findByText("Dit onderdeel hoort niet bij uw gemeente."),
      ).toBeVisible();
    });

    it("toont geen foutmelding als de bron geen persoon teruggeeft zonder fout", async () => {
      render(
        MockAccountPage({
          mocks: [
            {
              ...getPersoon,
              result: { data: { getPersoonV2: null } },
            },
            getUserDigitaleAdressen,
          ],
        }),
      );

      expect(
        await (await blok("Contactgegevens")).findByText("test2@test.nl"),
      ).toBeVisible();
      expect(screen.queryByRole("alert")).not.toBeInTheDocument();
    });
  });

  itIsAccessible(
    () => MockAccountPage(),
    () => screen.findByTestId("persoonsgegevens-firstname"),
  );
});
