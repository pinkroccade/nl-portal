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
import { render, screen, within } from "@testing-library/react";
import { IntlProvider } from "react-intl";
import {
  DEFAULT_LOCALES,
  NL_NL_MESSAGES,
} from "@nl-portal/nl-portal-localization";
import ToegankelijkheidPage from "../../pages/ToegankelijkheidPage";
import FrontendConfigContext from "../../contexts/FrontendConfigContext";
import { itIsAccessible } from "../axe";

const nlNL = NL_NL_MESSAGES[DEFAULT_LOCALES.DUTCH];

type Kleuren = Record<string, { color: string; background: string }>;

/** Een geslaagd thema: donkerblauw en wit, alles ruim boven de grenzen. */
const GESLAAGD: Kleuren = {
  tekst: { color: "rgb(0, 0, 0)", background: "rgb(255, 255, 255)" },
  link: { color: "rgb(0, 74, 145)", background: "rgb(255, 255, 255)" },
  knop: { color: "rgb(255, 255, 255)", background: "rgb(0, 74, 145)" },
  footer: { color: "rgb(255, 255, 255)", background: "rgb(0, 74, 145)" },
  focus: { color: "rgb(0, 74, 145)", background: "rgb(255, 255, 255)" },
};

/** Generiek testthema: wit op een middenblauw van circa 3:1; alleen de knop faalt. */
const ONVOLDOENDE: Kleuren = {
  ...GESLAAGD,
  knop: { color: "rgb(255, 255, 255)", background: "rgb(91, 141, 239)" },
};

/** De browser meet berekende stijlen; jsdom kent die niet, dus levert de test ze per kleurpaar. */
const meetKleuren = (kleuren: Kleuren, zonderFocusRand = false) => {
  const echt = window.getComputedStyle.bind(window);
  vi.spyOn(window, "getComputedStyle").mockImplementation((element) => {
    const paar = element.closest("[data-paar]")?.getAttribute("data-paar");
    const kleur = paar ? kleuren[paar] : undefined;
    const waarden: Record<string, string> = {
      color: kleur?.color ?? "rgb(0, 0, 0)",
      outlineColor: kleur?.color ?? "rgb(0, 0, 0)",
      outlineStyle: zonderFocusRand && paar === "focus" ? "none" : "dashed",
      outlineWidth: zonderFocusRand && paar === "focus" ? "0px" : "3px",
      backgroundColor: kleur?.background ?? "rgba(0, 0, 0, 0)",
      backgroundImage: "none",
    };
    const stijl = echt(element);
    return new Proxy(stijl, {
      get: (doel, naam) => {
        if (typeof naam === "string" && naam in waarden) return waarden[naam];
        const waarde = Reflect.get(doel, naam);
        return typeof waarde === "function" ? waarde.bind(doel) : waarde;
      },
    });
  });
};

const renderPagina = () =>
  render(
    <IntlProvider locale="nl" messages={nlNL}>
      <FrontendConfigContext.Provider
        value={
          {
            features: { theme: { title: "Testgemeente", footer: undefined } },
            markeerModuleUit: () => {},
            ververs: () => Promise.resolve(),
          } as never
        }
      >
        <ToegankelijkheidPage />
      </FrontendConfigContext.Provider>
    </IntlProvider>,
  );

describe("ToegankelijkheidPage", () => {
  beforeEach(() => meetKleuren(GESLAAGD));
  afterEach(() => vi.restoreAllMocks());

  it("toont per kleurpaar ratio, vereiste ratio en resultaat voor een geslaagd thema", async () => {
    renderPagina();

    const tabel = await screen.findByRole("table");
    const rijen = within(tabel).getAllByRole("row").slice(1);
    expect(rijen).toHaveLength(5);
    for (const rij of rijen) {
      expect(within(rij).getByText("Voldoet")).toBeInTheDocument();
    }
    // Zwart op wit: 21:1 tegen de vereiste 4,5:1, met de AAA-waarde ernaast.
    const tekstRij = rijen[0];
    expect(within(tekstRij).getByText("21,0:1")).toBeInTheDocument();
    expect(within(tekstRij).getByText("4,5:1")).toBeInTheDocument();
    expect(
      within(tekstRij).getByText(/7:1 \(AAA\) gehaald/),
    ).toBeInTheDocument();
    expect(screen.getByText(/alle gemeten kleurparen voldoen/i)).toBeVisible();
  });

  it("meldt een thema met onvoldoende contrast als niet voldaan, zonder iets te blokkeren", async () => {
    vi.restoreAllMocks();
    meetKleuren(ONVOLDOENDE);
    renderPagina();

    const tabel = await screen.findByRole("table");
    expect(within(tabel).getAllByText("Voldoet niet")).toHaveLength(1);
    expect(within(tabel).getAllByText("Voldoet")).toHaveLength(4);
    expect(screen.getByText(/niet alle kleurparen voldoen/i)).toBeVisible();
    // De pagina rapporteert alleen: de rest van de inhoud blijft gewoon zichtbaar.
    expect(
      screen.getByRole("heading", { name: /wat deze pagina niet dekt/i }),
    ).toBeVisible();
  });

  it("meet de focusrand op de echte linkcomponent met zijn eigen focusstijl, niet op een eigen inline-token", async () => {
    renderPagina();
    await screen.findByRole("table");

    const probe = document.querySelector('[data-paar="focus"] a');
    expect(probe).toHaveClass("denhaag-link", "denhaag-link--focus");
    expect(probe?.getAttribute("style") ?? "").not.toMatch(/outline/);
  });

  it("toont de focusrand als niet te meten wanneer het thema geen zichtbare omtrek geeft", async () => {
    vi.restoreAllMocks();
    meetKleuren(GESLAAGD, true);
    renderPagina();

    const tabel = await screen.findByRole("table");
    const rij = within(tabel).getByRole("row", { name: /focusrand/i });
    expect(within(rij).getByText(/niet te meten/i)).toBeInTheDocument();
    expect(screen.getByText(/niet alle kleurparen voldoen/i)).toBeVisible();
  });

  it("toont per paar een voorbeeld met de gemeten kleuren en dezelfde waarden als tekst", async () => {
    renderPagina();
    const tabel = await screen.findByRole("table");

    const linkRij = within(tabel).getByRole("row", {
      name: /link op de achtergrond/i,
    });
    // Link: #004a91 op wit, als tekst in de cel (kleur is nooit het enige kanaal).
    expect(within(linkRij).getByText("#004a91")).toBeInTheDocument();
    expect(within(linkRij).getByText("#ffffff")).toBeInTheDocument();
    const voorbeeld = linkRij.querySelector(
      "[aria-hidden='true']",
    ) as HTMLElement;
    expect(voorbeeld.style.color).toBe("rgb(0, 74, 145)");
    expect(voorbeeld.style.backgroundColor).toBe("rgb(255, 255, 255)");

    const focusRij = within(tabel).getByRole("row", {
      name: /focusrand op de achtergrond/i,
    });
    const focus = focusRij.querySelector("[aria-hidden='true']") as HTMLElement;
    expect(focus.style.outline).toContain("rgb(0, 74, 145)");
    expect(focus.style.backgroundColor).toBe("rgb(255, 255, 255)");
    expect(within(focusRij).getByText(/Focusrand:/)).toBeInTheDocument();
  });

  it("toont voor een niet te meten paar een neutrale placeholder zonder verzonnen kleuren", async () => {
    vi.restoreAllMocks();
    meetKleuren(GESLAAGD, true);
    renderPagina();

    const tabel = await screen.findByRole("table");
    const rij = within(tabel).getByRole("row", { name: /focusrand/i });
    const placeholder = rij.querySelector(
      "[aria-hidden='true']",
    ) as HTMLElement;
    expect(placeholder).toBeInTheDocument();
    expect(placeholder.getAttribute("style")).toBeNull();
    expect(within(rij).queryByText(/^#[0-9a-f]{6}$/)).not.toBeInTheDocument();
  });

  it("legt de norm, de meetmethode en de begrenzing uit en verwijst naar de eigen verklaring", async () => {
    renderPagina();
    await screen.findByRole("table");

    expect(screen.getAllByText(/WCAG 2\.2/).length).toBeGreaterThan(0);
    expect(
      screen.getByRole("heading", { name: /hoe is gemeten/i }),
    ).toBeVisible();
    expect(
      screen.getByRole("heading", { name: /wat deze pagina niet dekt/i }),
    ).toBeVisible();
    expect(
      screen.getByRole("heading", { name: /nl design system/i }),
    ).toBeVisible();
    expect(screen.getByText(/geen toegankelijkheidsverklaring/i)).toBeVisible();
  });

  it("toont datum en thema bovenaan voor print", async () => {
    renderPagina();
    await screen.findByRole("table");
    expect(screen.getByText(/Testgemeente/)).toBeVisible();
    expect(screen.getByText(/Gemeten op/)).toBeVisible();
  });

  itIsAccessible(() => (
    <IntlProvider locale="nl" messages={nlNL}>
      <ToegankelijkheidPage />
    </IntlProvider>
  ));
});
