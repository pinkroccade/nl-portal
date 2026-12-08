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
import { afterEach, describe, expect, it, vi } from "vitest";
import {
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from "@testing-library/react";
import { Navigate } from "react-router";
import { MockedResponse } from "@apollo/client";
import { AfvalDatumNauwkeurigheid } from "@nl-portal/nl-portal-api";
import { SessionContext } from "@nl-portal/nl-portal-authentication";
import {
  DEFAULT_LOCALES,
  EN_GB_MESSAGES,
  NL_NL_MESSAGES,
} from "@nl-portal/nl-portal-localization";
import { ArchiveIcon, GridIcon } from "@gemeente-denhaag/icons";
import AfvalPage from "../../pages/AfvalPage";
import Menu from "../../components/Menu";
import ModuleGate from "../../components/ModuleGate";
import TestProvider, { testPaths } from "../../providers/TestProvider";
import { itIsAccessible } from "../axe";
import { MockAfvalPage } from "../mock/pages/AfvalPage.mock";
import {
  CONTACT_URL,
  afvalMetGegevens,
  afvalVerbruik,
  getAfvalVerbruik,
  getAfvalVerbruikFout,
} from "../mock/data/afval.mock";

const tabellen = () => screen.getAllByRole("table");
const jaarkiezer = () =>
  screen.queryByRole("combobox", { name: "Belastingjaar" });
const contactLink = () =>
  screen.queryByRole("link", { name: "Neem contact op met de gemeente" });

describe("De AfvalPage", () => {
  describe("met gegevens", () => {
    const pagina = () =>
      MockAfvalPage({ mocks: [getAfvalVerbruik(afvalMetGegevens(2026))] });
    const wacht = () => screen.findAllByRole("table");

    it("toont de jaren uit afvalBelastingjaren met het laatste jaar gekozen", async () => {
      render(pagina());

      const kiezer = await screen.findByRole("combobox", {
        name: "Belastingjaar",
      });
      expect(kiezer).toHaveValue("2026");
      expect(
        within(kiezer)
          .getAllByRole("option")
          .map((optie) => optie.textContent),
      ).toEqual(["2024", "2025", "2026"]);
    });

    it("toont per lediging de datum, afvalsoort en het gewicht in kg", async () => {
      render(pagina());

      const [geleegd] = await wacht();
      expect(
        within(geleegd)
          .getAllByRole("row")
          .map((rij) => rij.textContent),
      ).toEqual([
        "DatumAfvalsoortGewicht (kg)",
        "2 maart 2026Restafval20",
        "16 maart 2026Groente-, fruit- en tuinafval12,5",
        "1 april 2026Restafval10",
      ]);
    });

    it("toont per storting de datum, afvalsoort, container en de liters", async () => {
      render(pagina());

      const [, stortingen] = await wacht();
      expect(
        within(stortingen)
          .getAllByRole("row")
          .map((rij) => rij.textContent),
      ).toEqual([
        "DatumAfvalsoortContainerLiters",
        "5 mei 2026GlasGlascontainer Markt120",
        "12 mei 2026RestafvalRestcontainer Markt50",
      ]);
    });

    it("telt kilo's en liters per afvalsoort apart op", async () => {
      render(pagina());

      const [, , totaal] = await wacht();
      expect(
        within(totaal)
          .getAllByRole("row")
          .map((rij) => rij.textContent),
      ).toEqual([
        "AfvalsoortTotaalEenheid",
        "Glas120liter",
        "Groente-, fruit- en tuinafval12,5kg",
        "Restafval30kg",
        "Restafval50liter",
      ]);
    });

    it("geeft elke kolomkop de role columnheader", async () => {
      render(pagina());

      const koppenPerTabel = [
        ["Datum", "Afvalsoort", "Gewicht (kg)"],
        ["Datum", "Afvalsoort", "Container", "Liters"],
        ["Afvalsoort", "Totaal", "Eenheid"],
      ];
      const tabellen = await wacht();
      for (const [index, tabel] of tabellen.entries()) {
        expect(
          within(tabel)
            .getAllByRole("columnheader")
            .map((kop) => kop.textContent),
        ).toEqual(koppenPerTabel[index]);
      }
    });

    it("zet elke tabel in een benoemde, focusbare region", async () => {
      render(pagina());
      await wacht();

      const titels = [
        "Wanneer is jouw afvalcontainer geleegd?",
        "Stortingen in verzamelcontainers",
        "Totaal per afvalsoort",
      ];
      const regios = screen.getAllByRole("region");
      expect(regios).toHaveLength(titels.length);
      for (const [index, region] of regios.entries()) {
        expect(region).toHaveAccessibleName(titels[index]);
        expect(region).toHaveAttribute("tabindex", "0");
        expect(region).toContainElement(tabellen()[index]);
      }
    });

    it("toont het woonadres en de inschrijfdatum pas na de knop", async () => {
      render(pagina());
      await wacht();

      expect(screen.queryByText("Ingeschreven sinds")).not.toBeInTheDocument();
      const knop = screen.getByRole("button", {
        name: "Controleer jouw woonadres",
      });
      expect(knop).toHaveAttribute("aria-expanded", "false");

      fireEvent.click(knop);

      expect(
        screen.getByRole("button", { name: "Verberg jouw woonadres" }),
      ).toHaveAttribute("aria-expanded", "true");
      expect(screen.getByText("Ingeschreven sinds")).toBeVisible();
      expect(screen.getByText("Markt 12A-2, 4901 EA Oosterhout")).toBeVisible();
      expect(screen.getByText("1 mei 2020")).toBeVisible();

      fireEvent.click(
        screen.getByRole("button", { name: "Verberg jouw woonadres" }),
      );

      expect(screen.queryByText("Ingeschreven sinds")).not.toBeInTheDocument();
    });

    itIsAccessible(pagina, wacht);
  });

  describe("tijdens het laden", () => {
    it("toont een skeleton voor de pagina", () => {
      render(MockAfvalPage({ mocks: [getAfvalVerbruik(afvalMetGegevens())] }));

      expect(screen.getAllByLabelText("Aan het laden").length).toBeGreaterThan(
        0,
      );
    });
  });

  describe("leeg", () => {
    it("toont de lege tekst van geleegd en houdt stortingen en totaal", async () => {
      render(
        MockAfvalPage({
          mocks: [
            getAfvalVerbruik({
              ...afvalMetGegevens(2026),
              ledigingen: [],
            }),
          ],
        }),
      );

      expect(
        await screen.findByText("In 2026 is jouw afvalcontainer niet geleegd."),
      ).toBeVisible();
      expect(
        screen.getByText("Stortingen in verzamelcontainers"),
      ).toBeVisible();
      expect(screen.getByText("Totaal per afvalsoort")).toBeVisible();
      expect(
        screen.queryByText("Er zijn in 2026 geen stortingen geregistreerd."),
      ).not.toBeInTheDocument();
      expect(tabellen()).toHaveLength(2);
    });

    it("toont de lege tekst van stortingen en houdt geleegd en totaal", async () => {
      render(
        MockAfvalPage({
          mocks: [
            getAfvalVerbruik({
              ...afvalMetGegevens(2026),
              stortingen: [],
            }),
          ],
        }),
      );

      expect(
        await screen.findByText(
          "Er zijn in 2026 geen stortingen geregistreerd.",
        ),
      ).toBeVisible();
      expect(screen.getByText("Totaal per afvalsoort")).toBeVisible();
      expect(
        screen.queryByText("In 2026 is jouw afvalcontainer niet geleegd."),
      ).not.toBeInTheDocument();
      expect(tabellen()).toHaveLength(2);
    });

    it("toont beide lege teksten en geen totaaltabel", async () => {
      render(MockAfvalPage({ mocks: [getAfvalVerbruik(afvalVerbruik())] }));

      expect(
        await screen.findByText("In 2026 is jouw afvalcontainer niet geleegd."),
      ).toBeVisible();
      expect(
        screen.getByText("Er zijn in 2026 geen stortingen geregistreerd."),
      ).toBeVisible();
      expect(
        screen.queryByText("Totaal per afvalsoort"),
      ).not.toBeInTheDocument();
      expect(screen.queryByRole("table")).not.toBeInTheDocument();
    });

    describe("beide leeg", () => {
      itIsAccessible(
        () => MockAfvalPage({ mocks: [getAfvalVerbruik(afvalVerbruik())] }),
        () => screen.findByText("In 2026 is jouw afvalcontainer niet geleegd."),
      );
    });
  });

  describe("fouttoestanden", () => {
    const toestanden = [
      {
        code: "AFVAL_GEEN_ADRES",
        titel: "Er is geen woonadres gevonden",
        kiezer: false,
        contact: true,
      },
      {
        code: "AFVAL_INSCHRIJFDATUM_ONTBREEKT",
        titel: "Wij weten niet sinds wanneer je hier woont",
        kiezer: false,
        contact: true,
      },
      {
        code: "AFVAL_ADRES_ONBEKEND",
        titel: "Jouw woonadres is niet bekend bij de afvalregistratie",
        kiezer: false,
        contact: true,
      },
      {
        code: "AFVAL_PERIODE_ONGELDIG",
        titel: "Dit belastingjaar kunnen wij niet laten zien",
        kiezer: true,
        contact: false,
      },
      {
        code: "AFVAL_NIET_BIJ_MACHTIGING",
        titel: "Je kunt het afval van een ander nog niet bekijken",
        kiezer: false,
        contact: false,
      },
      {
        code: "AFVAL_ALLEEN_VOOR_BURGER",
        titel: "Mijn afval is er alleen voor burgers",
        kiezer: false,
        contact: false,
      },
      {
        code: "KOPPELING_FOUT",
        titel: "Het ophalen van jouw afval is niet gelukt",
        kiezer: true,
        contact: true,
        referentie: true,
      },
      {
        code: "MODULE_NOT_AVAILABLE",
        titel: "Mijn afval is tijdelijk niet beschikbaar",
        kiezer: false,
        contact: false,
      },
    ];

    const pagina = (code: string) =>
      MockAfvalPage({
        mocks: [getAfvalVerbruikFout(2026, code, "abc-123")],
      });
    // Het referentienummer staat in een `code`-element, zodat het in één klik te selecteren is.
    const referentieCode = () =>
      screen.getByText("abc-123", { selector: "code" });

    describe.each(toestanden)("$code", (toestand) => {
      it("toont de melding en alleen de onderdelen uit het schermontwerp", async () => {
        render(pagina(toestand.code));

        expect(await screen.findByText(toestand.titel)).toBeVisible();
        expect(screen.queryByRole("table")).not.toBeInTheDocument();
        expect(
          screen.queryByText("Controleer jouw woonadres"),
        ).not.toBeInTheDocument();
        if (toestand.kiezer)
          expect(
            await screen.findByRole("combobox", { name: "Belastingjaar" }),
          ).toBeVisible();
        else expect(jaarkiezer()).not.toBeInTheDocument();

        if (toestand.contact) {
          expect(contactLink()).toHaveAttribute("href", CONTACT_URL);
        } else {
          expect(contactLink()).not.toBeInTheDocument();
        }
        if (toestand.referentie) {
          expect(screen.getByText(/Referentienummer:/)).toBeVisible();
          expect(referentieCode()).toBeVisible();
        } else {
          expect(
            screen.queryByText(/Referentienummer/),
          ).not.toBeInTheDocument();
        }
      });

      itIsAccessible(
        () => pagina(toestand.code),
        () => screen.findByText(toestand.titel),
      );
    });

    it("toont AFVAL_ALLEEN_VOOR_BURGER als informatiemelding zonder kiezer, link of referentie", async () => {
      render(pagina("AFVAL_ALLEEN_VOOR_BURGER"));

      expect(
        await screen.findByText("Mijn afval is er alleen voor burgers"),
      ).toBeVisible();
      expect(
        screen.getByText(
          "Je bent ingelogd namens een organisatie. Afvalgegevens zijn er alleen voor een burger, op het eigen woonadres.",
        ),
      ).toBeVisible();
      const status = screen.getByRole("status");
      expect(status).toHaveTextContent("Mijn afval is er alleen voor burgers");
      expect(screen.queryByRole("alert")).not.toBeInTheDocument();
      expect(jaarkiezer()).not.toBeInTheDocument();
      expect(contactLink()).not.toBeInTheDocument();
      expect(screen.queryByText(/Referentienummer/)).not.toBeInTheDocument();
    });

    it("heeft de melding voor AFVAL_ALLEEN_VOOR_BURGER in het Nederlands en het Engels", () => {
      const nl = NL_NL_MESSAGES[DEFAULT_LOCALES.DUTCH];
      const en = EN_GB_MESSAGES[DEFAULT_LOCALES.ENGLISH];
      const melding = (messages: typeof nl) => ({
        titel: messages["afval.fout.AFVAL_ALLEEN_VOOR_BURGER.title"],
        tekst: messages["afval.fout.AFVAL_ALLEEN_VOOR_BURGER.text"],
      });

      expect(melding(nl)).toEqual({
        titel: "Mijn afval is er alleen voor burgers",
        tekst:
          "Je bent ingelogd namens een organisatie. Afvalgegevens zijn er alleen voor een burger, op het eigen woonadres.",
      });
      expect(melding(en)).toEqual({
        titel: "Mijn afval is only for citizens",
        tekst:
          "You are logged in on behalf of an organisation. Waste data is only available to citizens, for their own home address.",
      });
    });

    it.each(["MODULE_NIET_GECONFIGUREERD", "TENANT_ONTBREEKT"])(
      "toont de koppelingsfout met de code %s, die geen eigen melding heeft, zoals KOPPELING_FOUT",
      async (code) => {
        render(pagina(code));

        expect(
          await screen.findByText("Het ophalen van jouw afval is niet gelukt"),
        ).toBeVisible();
        expect(contactLink()).toHaveAttribute("href", CONTACT_URL);
        expect(referentieCode()).toBeVisible();
      },
    );

    it("laat de contactlink weg zonder contactUrl van de gemeente", async () => {
      render(
        MockAfvalPage({
          contactUrl: null,
          mocks: [getAfvalVerbruikFout(2026, "AFVAL_GEEN_ADRES")],
        }),
      );

      expect(
        await screen.findByText("Er is geen woonadres gevonden"),
      ).toBeVisible();
      expect(contactLink()).not.toBeInTheDocument();
      expect(screen.getByText("Neem contact op met de gemeente")).toBeVisible();
    });

    it("valt bij een onbekende code terug op de algemene weergave van de uitkomst", async () => {
      render(
        MockAfvalPage({
          mocks: [getAfvalVerbruikFout(2026, "IETS_NIEUWS", "abc-123")],
        }),
      );

      expect(
        await screen.findByText(
          "Er ging iets niet goed, probeer het later opnieuw.",
        ),
      ).toBeVisible();
      expect(screen.getByRole("alert")).toHaveAttribute(
        "data-uitkomst",
        "onverwacht",
      );
      expect(screen.queryByRole("table")).not.toBeInTheDocument();
      expect(contactLink()).not.toBeInTheDocument();
    });
  });

  describe("de inschrijfdatum in het inschrijfjaar", () => {
    const inschrijfjaar = (
      overrides: Parameters<typeof afvalVerbruik>[0],
      contactUrl?: string | null,
    ) =>
      MockAfvalPage({
        contactUrl,
        mocks: [
          getAfvalVerbruik(
            afvalVerbruik({ inschrijfdatum: "2026-03-14", ...overrides }),
          ),
        ],
      });

    it.each([
      [AfvalDatumNauwkeurigheid.Dag, "14 maart 2026"],
      [AfvalDatumNauwkeurigheid.Maand, "maart 2026"],
      [AfvalDatumNauwkeurigheid.Jaar, "2026"],
    ])(
      "volgt bij nauwkeurigheid %s de datum %s in de melding en achter de knop",
      async (inschrijfdatumNauwkeurigheid, datum) => {
        render(inschrijfjaar({ inschrijfdatumNauwkeurigheid }));

        expect(
          await screen.findByText(
            `In 2026 zie je gegevens vanaf ${datum}. Dat is de dag dat je op dit adres bent gaan wonen.`,
          ),
        ).toBeVisible();

        fireEvent.click(
          screen.getByRole("button", { name: "Controleer jouw woonadres" }),
        );

        expect(
          within(
            screen.getByRole("group", { name: "Jouw woonadres" }),
          ).getByText(datum),
        ).toBeVisible();
      },
    );

    it("toont de periode-melding niet in een ander jaar dan het inschrijfjaar", async () => {
      render(
        MockAfvalPage({
          mocks: [
            getAfvalVerbruik(afvalVerbruik({ inschrijfdatum: "2025-03-14" })),
          ],
        }),
      );

      expect(
        await screen.findByText("In 2026 is jouw afvalcontainer niet geleegd."),
      ).toBeVisible();
      expect(
        screen.queryByText(/zie je gegevens vanaf/),
      ).not.toBeInTheDocument();
    });

    describe("onvolledig, met link", () => {
      itIsAccessible(
        () => inschrijfjaar({ inschrijfdatumOnvolledig: true }),
        () => screen.findByText(/De exacte inschrijfdatum/),
      );
    });

    it("vervangt de periode-melding door de melding over een onvolledige datum, met een link naar de gemeente", async () => {
      render(inschrijfjaar({ inschrijfdatumOnvolledig: true }));

      expect(
        await screen.findByText(
          /De exacte inschrijfdatum op je woonadres is onbekend. Hierdoor worden mogelijk niet alle gegevens getoond. Klopt het niet\? Neem dan/,
        ),
      ).toBeVisible();
      expect(
        screen.getByRole("link", { name: "contact op met de gemeente" }),
      ).toHaveAttribute("href", CONTACT_URL);
      expect(
        screen.queryByText(/zie je gegevens vanaf/),
      ).not.toBeInTheDocument();
    });

    it("toont de melding over een onvolledige datum zonder link als de gemeente geen contactUrl heeft", async () => {
      render(inschrijfjaar({ inschrijfdatumOnvolledig: true }, null));

      expect(await screen.findByText(/De exacte inschrijfdatum/)).toBeVisible();
      expect(screen.getByText(/contact op met de gemeente/)).toBeVisible();
      expect(
        screen.queryByRole("link", { name: /contact op met de gemeente/ }),
      ).not.toBeInTheDocument();
    });

    it("toont de melding over een onvolledige datum niet buiten het inschrijfjaar", async () => {
      render(
        MockAfvalPage({
          mocks: [
            getAfvalVerbruik(
              afvalVerbruik({
                inschrijfdatum: "2025-03-14",
                inschrijfdatumOnvolledig: true,
              }),
            ),
          ],
        }),
      );

      expect(
        await screen.findByText("In 2026 is jouw afvalcontainer niet geleegd."),
      ).toBeVisible();
      expect(
        screen.queryByText(/De exacte inschrijfdatum/),
      ).not.toBeInTheDocument();
    });
  });

  describe("de jaarkiezer", () => {
    it("vraagt na een jaarwissel het gekozen belastingjaar op", async () => {
      render(
        MockAfvalPage({
          mocks: [
            getAfvalVerbruik(afvalMetGegevens(2026)),
            getAfvalVerbruik(
              afvalVerbruik({
                belastingjaar: 2025,
                ledigingen: [
                  {
                    datumTijd: "2025-06-02T08:00:00Z",
                    fractieCode: "PAP",
                    fractieOmschrijving: "Papier",
                    gewichtInKg: 7,
                  },
                ],
              }),
            ),
          ],
        }),
      );

      const kiezer = await screen.findByRole("combobox", {
        name: "Belastingjaar",
      });
      await screen.findAllByRole("table");
      expect(screen.queryByText("Papier")).not.toBeInTheDocument();

      fireEvent.change(kiezer, { target: { value: "2025" } });

      expect((await screen.findAllByText("Papier")).length).toBeGreaterThan(0);
      expect(screen.queryByText("Restafval")).not.toBeInTheDocument();
      expect(
        screen.getByRole("combobox", { name: "Belastingjaar" }),
      ).toHaveValue("2025");
      expect(screen.getByRole("combobox", { name: "Belastingjaar" })).toBe(
        kiezer,
      );
    });
  });
});

describe("Mijn afval in het menu en als route", () => {
  const echteFetch = globalThis.fetch;

  afterEach(() => {
    vi.stubGlobal("fetch", echteFetch);
  });

  const zetModules = (modules: Record<string, unknown>) =>
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const respons = await echteFetch(input, init);
        if (!String(input).includes("/public/frontend")) return respons;
        const features = (await respons.json()) as {
          modules: Record<string, unknown>;
        };
        features.modules = { ...features.modules, ...modules };
        return {
          ok: true,
          status: 200,
          headers: new Headers(),
          json: () => Promise.resolve(features),
        } as Response;
      }),
    );

  // Dezelfde bedrading als app/src/constants: een eigen groep, de module "afval" en alleen voor burgers.
  const navigationItems = [
    [{ titleTranslationKey: "overview", path: "/", icon: GridIcon }],
    [
      {
        titleTranslationKey: "afval",
        path: testPaths.afval,
        icon: ArchiveIcon,
        module: "afval",
        alleenBurger: true,
      },
    ],
  ];
  const routes = [
    { path: "/", element: <Menu /> },
    {
      path: testPaths.afval,
      element: (
        <ModuleGate
          module="afval"
          alleenBurger
          fallback={<Navigate to="/404" />}
        >
          <AfvalPage />
        </ModuleGate>
      ),
    },
    { path: "/404", element: <p>pagina niet gevonden</p> },
  ];

  const menu = (bedrijf = false) => {
    const provider = (
      <TestProvider
        mocks={[]}
        routes={routes}
        navigationItems={navigationItems}
        initialIndex={0}
        initialEntries={["/"]}
      />
    );
    return render(
      bedrijf ? (
        <SessionContext.Provider
          value={
            {
              sessie: { ingelogd: true, vertegenwoordigde: "bedrijf" },
              isCompany: true,
              isProxy: false,
              markeerVerlopen: () => {},
              logout: () => {},
            } as never
          }
        >
          {provider}
        </SessionContext.Provider>
      ) : (
        provider
      ),
    );
  };

  const route = (
    bedrijf = false,
    mocks: MockedResponse<Record<string, unknown>>[] = [],
  ) => {
    const provider = (
      <TestProvider
        mocks={mocks}
        routes={routes}
        navigationItems={navigationItems}
        initialIndex={0}
        initialEntries={[testPaths.afval]}
      />
    );
    return render(
      bedrijf ? (
        <SessionContext.Provider
          value={
            {
              sessie: { ingelogd: true, vertegenwoordigde: "bedrijf" },
              isCompany: true,
              isProxy: false,
              markeerVerlopen: () => {},
              logout: () => {},
            } as never
          }
        >
          {provider}
        </SessionContext.Provider>
      ) : (
        provider
      ),
    );
  };

  const menuLink = () => screen.queryByRole("link", { name: "Mijn afval" });

  it("geeft een burger bij een module die aan staat het menu-item en de pagina", async () => {
    menu();

    expect(
      await screen.findByRole("link", { name: "Mijn afval" }),
    ).toHaveAttribute("href", testPaths.afval);
  });

  it("geeft geen menu-item als de module uit staat", async () => {
    zetModules({ afval: { enabled: false, status: "unknown" } });
    menu();

    await screen.findByRole("link", { name: "Overzicht" });
    await waitFor(() => expect(menuLink()).not.toBeInTheDocument());
  });

  it("geeft geen route als de module uit staat", async () => {
    zetModules({ afval: { enabled: false, status: "unknown" } });
    route();

    expect(await screen.findByText("pagina niet gevonden")).toBeVisible();
    expect(
      screen.queryByRole("heading", { name: "Mijn afval" }),
    ).not.toBeInTheDocument();
  });

  it("geeft een bedrijf geen menu-item, ook niet als de module aan staat", async () => {
    menu(true);

    await screen.findByRole("link", { name: "Overzicht" });
    await waitFor(() => expect(menuLink()).not.toBeInTheDocument());
  });

  it("geeft een bedrijf geen route, ook niet als de module aan staat", async () => {
    route(true);

    expect(await screen.findByText("pagina niet gevonden")).toBeVisible();
    expect(
      screen.queryByRole("heading", { name: "Mijn afval" }),
    ).not.toBeInTheDocument();
  });

  it("meldt een gedegradeerde module één keer: door de ModuleGate, niet nog eens door de pagina", async () => {
    zetModules({ afval: { enabled: true, status: "degraded" } });
    route(false, [getAfvalVerbruikFout(2026, "MODULE_NOT_AVAILABLE")]);

    const kop = await screen.findByRole("heading", { name: "Mijn afval" });
    expect(kop).toBeVisible();
    const melding = await screen.findByText("Tijdelijk niet beschikbaar");
    expect(melding).toBeVisible();
    expect(
      screen.queryByText("Mijn afval is tijdelijk niet beschikbaar"),
    ).not.toBeInTheDocument();
  });

  it("zet het menu-item in een eigen groep, gescheiden van de rest van het menu", async () => {
    menu();

    const link = await screen.findByRole("link", { name: "Mijn afval" });
    const lijsten = screen.getAllByRole("list");
    expect(lijsten).toHaveLength(2);
    expect(lijsten[1]).toContainElement(link);
  });
});
