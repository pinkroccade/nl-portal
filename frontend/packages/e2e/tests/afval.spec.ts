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
import { expect, test, type Browser, type Page } from "@playwright/test";
import { BOSRAND } from "../support/omgeving";
import { logInAlsPersoon } from "../support/inloggen";
import { neemWaar, verwacht } from "../support/rapport";

// Mijn afval tegen de Diftar-mock (#934): `mise run smoke:stack` zet met de profielen brp-mock en afval de BRP-mock van De Bosrand
// met de demo-personen en de Diftar-mock op (docker-compose/compose.e2e.yaml). Elke testpersoon van de DigiD-simulator woont op een
// ander adres van de dataset van de mock (docker-compose/README.md, "Afval (Diftar-mock)"): veel ledigingen, een bekend adres zonder
// gegevens, of een adres dat de mock niet kent. De dataset zit in het mock-image, dus hier staan geen aantallen of gewichten vast.

// De teksten van de pagina, letterlijk uit nl-nl.ts (sleutels tussen haakjes).
const TEKST = {
  menu: "Mijn afval", // pageTitles.afval
  titel: "Mijn afval", // afval.title
  jaarLabel: "Belastingjaar", // afval.jaar.label
  laden: "Jouw afval wordt geladen", // afval.laden
  geleegdTitle: "Wanneer is jouw afvalcontainer geleegd?", // afval.geleegd.title
  stortingenTitle: "Stortingen in verzamelcontainers", // afval.stortingen.title
  totaalTitle: "Totaal per afvalsoort", // afval.totaal.title
  // afval.geleegd.empty en afval.stortingen.empty, met het jaar uit de kiezer op de plek van {jaar}
  geleegdEmpty: (jaar: string) =>
    `In ${jaar} is jouw afvalcontainer niet geleegd.`,
  stortingenEmpty: (jaar: string) =>
    `Er zijn in ${jaar} geen stortingen geregistreerd.`,
  // afval.fout.AFVAL_ADRES_ONBEKEND.title en .text
  adresOnbekendTitle: "Jouw woonadres is niet bekend bij de afvalregistratie",
  adresOnbekendText:
    "De afvalregistratie van de gemeente kent jouw woonadres niet. Probeer het later nog eens. Blijft dit gebeuren?",
};

/**
 * Logt in als de testpersoon in een eigen browsercontext en opent Mijn afval via het menu. De toets begint zodra de pagina zelf
 * geladen is; of de jaarkiezer en de gegevens er staan, bepaalt de pagina per persoon.
 */
const mijnAfvalVan = async (
  browser: Browser,
  gebruikersnaam: string,
  toets: (page: Page) => Promise<void>,
): Promise<void> => {
  const context = await browser.newContext({ locale: "nl-NL" });
  try {
    const page = await context.newPage();
    await logInAlsPersoon(page, BOSRAND, gebruikersnaam);

    await page
      .getByRole("navigation")
      .getByRole("link", { name: TEKST.menu })
      .first()
      .click();
    await expect(
      page.getByRole("heading", { name: TEKST.titel }),
    ).toBeVisible();
    await toets(page);
  } finally {
    await context.close();
  }
};

/** De jaarkiezer van de pagina, met het jaar dat nu gekozen is. */
const gekozenJaar = async (page: Page): Promise<string> => {
  const kiezer = page.getByRole("combobox", { name: TEKST.jaarLabel });
  await expect(kiezer).toBeVisible();
  return kiezer.inputValue();
};

/** Wacht tot de pagina klaar is met laden (geen laadstatus meer) en toon dat er geen foutmelding staat. */
const geenFoutmelding = async (page: Page): Promise<void> => {
  await expect(page.getByRole("status", { name: TEKST.laden })).toHaveCount(0);
  await expect(page.getByRole("alert")).toHaveCount(0);
};

test("afval: Vera Veenstra ziet haar ledigingen, stortingen en het totaal, en kiest een ander belastingjaar", async ({
  browser,
}, info) => {
  verwacht(
    info,
    "Na inloggen als vera (veel ledigingen) toont Mijn afval de titel, de secties met ledigingen en met stortingen en het totaal per afvalsoort, elk met kolomkoppen; na het kiezen van een ander belastingjaar staat dat jaar in de kiezer en toont de pagina geen foutmelding",
  );
  await mijnAfvalVan(browser, "vera", async (page) => {
    for (const kop of [
      TEKST.geleegdTitle,
      TEKST.stortingenTitle,
      TEKST.totaalTitle,
    ]) {
      await expect(page.getByRole("heading", { name: kop })).toBeVisible();
    }
    const kolomkoppen = await page.getByRole("columnheader").count();
    expect(kolomkoppen, "aantal kolomkoppen op de pagina").toBeGreaterThan(0);

    // De jaarkiezer: kies een ander jaar dan het gekozen (het laatste) jaar.
    const kiezer = page.getByRole("combobox", { name: TEKST.jaarLabel });
    const gekozen = await gekozenJaar(page);
    const [ander] = (await kiezer.locator("option").allTextContents()).filter(
      (jaar) => jaar !== gekozen,
    );
    if (!ander) throw new Error("de jaarkiezer heeft maar één jaar");
    await kiezer.selectOption(ander);
    await expect(kiezer).toHaveValue(ander);
    await geenFoutmelding(page);
    neemWaar(
      info,
      `titel, twee sectiekoppen en de totaaltabel zichtbaar, ${kolomkoppen} kolomkoppen; kiezer van ${gekozen} naar ${ander}, geen foutmelding`,
    );
  });
});

test("afval: Lieke Leegwater woont op een bekend adres zonder ledigingen of stortingen en ziet per sectie de lege toestand", async ({
  browser,
}, info) => {
  verwacht(
    info,
    "Na inloggen als lieke (bekend adres, geen gegevens) toont Mijn afval bij de ledigingen en bij de stortingen de melding dat er in het gekozen belastingjaar niets is geregistreerd, zonder tabellen en zonder foutmelding",
  );
  await mijnAfvalVan(browser, "lieke", async (page) => {
    const jaar = await gekozenJaar(page);
    await expect(page.getByText(TEKST.geleegdEmpty(jaar))).toBeVisible();
    await expect(page.getByText(TEKST.stortingenEmpty(jaar))).toBeVisible();
    await expect(page.getByRole("table")).toHaveCount(0);
    await geenFoutmelding(page);
    neemWaar(info, `lege toestand voor beide secties in ${jaar}`);
  });
});

test("afval: Merel Kooyman woont op een adres dat de afvalregistratie niet kent en ziet die melding", async ({
  browser,
}, info) => {
  verwacht(
    info,
    "Na inloggen als merel (adres onbekend bij de Diftar-mock) toont Mijn afval de melding dat het woonadres niet bekend is bij de afvalregistratie",
  );
  await mijnAfvalVan(browser, "merel", async (page) => {
    const melding = page.getByRole("alert");
    await expect(melding).toContainText(TEKST.adresOnbekendTitle);
    await expect(melding).toContainText(TEKST.adresOnbekendText);
    await expect(page.getByRole("table")).toHaveCount(0);
    neemWaar(info, "melding AFVAL_ADRES_ONBEKEND met kop en tekst");
  });
});
