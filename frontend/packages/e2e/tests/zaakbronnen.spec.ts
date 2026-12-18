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

// Mijn zaken met meer dan één zaakbron (epic #1086, ticket #1103): `mise run smoke:stack` zet naast de BRP-mock Open Zaak (de
// hoofdbron `zaken`, met de demo-fixtures) en de zaakbron-mock (de bron `vergunningen`, #1101) op. Het scenario van de tweede bron
// volgt uit de testpersoon (docker-compose/README.md, "Tweede zaakbron"): Merel heeft zaken in beide bronnen, Fenna krijgt een 503
// van de tweede bron. De traag-scenario's (Tim, 20 s) en "alle bronnen falen" staan hier niet in: de deadline per bron volgt in
// #1099, en een uitgevallen hoofdbron zou de gedeelde stack voor de overige scenario's verstoren.

// De teksten van de pagina, letterlijk uit nl-nl.ts (sleutels tussen haakjes).
const TEKST = {
  menu: "Mijn zaken", // pageTitles.cases
  lopend: "Lopende zaken", // titles.currentCases
  leeg: "Er zijn geen zaken.", // casesList.empty
  onvolledigTitel: "Uw overzicht is mogelijk niet volledig", // zaken.onvolledig.title
  bronLabel: "Vergunningen", // bronlabel van de tweede bron in het tenantbestand
  afkomstigUit: "Afkomstig uit", // caseDetails.bron
};

// Vaste gegevens uit de fixtures: de zaak van Merel in Open Zaak (docker-compose/imports/openzaak/fixtures/zaken.json) en haar
// kapvergunning in de zaakbron-mock (docker-compose/imports/zaakbron-mock/expectations.json).
const ZAAK_HOOFDBRON = "ZAAK-2024-0000000001";
const ZAAK_VERGUNNING = "ZAAK-2026-0001102";

/** Logt in als de testpersoon in een eigen browsercontext en opent Mijn zaken via het menu. */
const mijnZakenVan = async (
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
    await expect(page.getByRole("heading", { name: TEKST.menu })).toBeVisible();
    await toets(page);
  } finally {
    await context.close();
  }
};

/**
 * Het paneel met lopende zaken. De mock van de tweede bron negeert het filter open of gesloten (README van docker-compose), dus
 * dezelfde zaak staat ook bij de afgeronde zaken: de toetsen kijken alleen naar dit paneel.
 */
const lopendePanel = (page: Page) =>
  page.getByRole("tabpanel", { name: TEKST.lopend });

/** De melding "onvolledig" (`role="status"`) in het paneel met lopende zaken, herkenbaar aan zijn kenmerk voor ontbrekende bronnen. */
const onvolledigMelding = (page: Page) =>
  lopendePanel(page).locator('[role="status"][data-onvolledig="bronnen"]');

test("zaken: Merel Kooyman ziet zaken uit Open Zaak en uit de vergunningen in één lijst, zonder melding", async ({
  browser,
}, info) => {
  verwacht(
    info,
    "Na inloggen als merel toont Mijn zaken bij de lopende zaken zowel de zaak uit de hoofdbron als de kapvergunning uit de tweede bron, zonder melding dat het overzicht onvolledig is",
  );
  await mijnZakenVan(browser, "merel", async (page) => {
    await expect(lopendePanel(page).getByText(ZAAK_HOOFDBRON)).toBeVisible();
    await expect(lopendePanel(page).getByText(ZAAK_VERGUNNING)).toBeVisible();
    await expect(onvolledigMelding(page)).toHaveCount(0);
    await expect(page.getByText(TEKST.leeg)).toHaveCount(0);
    // De lijst toont geen bron (besluit 6 van #1086): het bronlabel staat alleen in het detail.
    await expect(lopendePanel(page).getByText(TEKST.bronLabel)).toHaveCount(0);
    neemWaar(
      info,
      `${ZAAK_HOOFDBRON} (hoofdbron) en ${ZAAK_VERGUNNING} (vergunningen) in één lijst, geen melding`,
    );
  });
});

/** Opent het detail van de zaak met dit zaaknummer via de kaart in het paneel met lopende zaken. */
const openDetail = async (page: Page, zaaknummer: string): Promise<void> => {
  await lopendePanel(page)
    .locator(".denhaag-case-card", { hasText: zaaknummer })
    .getByRole("link")
    .first()
    .click();
};

/**
 * Wacht tot het detail echt getoond wordt. De adresbalk springt eerder om dan de pagina: tot de detailpagina geladen is staat de
 * lijst nog in beeld, met dezelfde zaak in beide tabpanels (zie lopendePanel). Een tekstmatch zonder deze wacht raakt dan twee
 * elementen (strict mode violation).
 */
const wachtOpDetail = async (page: Page): Promise<void> => {
  await expect(page.getByRole("tabpanel")).toHaveCount(0);
};

test("zaken: het detail van een zaak toont zijn bron, ook voor de zaak uit de tweede bron", async ({
  browser,
}, info) => {
  verwacht(
    info,
    "Het detail van de kapvergunning heeft een adres met de bronsleutel vergunningen en toont 'Afkomstig uit Vergunningen'; het detail van de zaak uit de hoofdbron heeft een adres met de bronsleutel zaken en toont het zaaknummer",
  );
  await mijnZakenVan(browser, "merel", async (page) => {
    await openDetail(page, ZAAK_VERGUNNING);
    await expect(page).toHaveURL(/\/zaken\/vergunningen\/[0-9a-f-]{36}$/);
    await wachtOpDetail(page);
    await expect(page.getByText(ZAAK_VERGUNNING)).toBeVisible();
    await expect(page.getByText(TEKST.afkomstigUit)).toBeVisible();
    await expect(
      page.getByText(TEKST.bronLabel, { exact: true }),
    ).toBeVisible();

    await page.goBack();
    await openDetail(page, ZAAK_HOOFDBRON);
    await expect(page).toHaveURL(/\/zaken\/zaken\/[0-9a-f-]{36}$/);
    await wachtOpDetail(page);
    await expect(page.getByText(ZAAK_HOOFDBRON)).toBeVisible();
    neemWaar(
      info,
      "detail met bron vergunningen (Afkomstig uit Vergunningen) en detail van de hoofdbron met het zaaknummer",
    );
  });
});

test("zaken: Fenna Falen ziet 'onvolledig' omdat de tweede bron een 503 geeft, en nooit 'geen zaken'", async ({
  browser,
}, info) => {
  verwacht(
    info,
    "Na inloggen als fenna (zaakbron-mock geeft 503) toont Mijn zaken de melding dat het overzicht mogelijk niet volledig is met de naam van de bron, en niet de tekst 'Er zijn geen zaken.' ook al is de lijst leeg",
  );
  await mijnZakenVan(browser, "fenna", async (page) => {
    const melding = onvolledigMelding(page);
    await expect(melding).toBeVisible();
    await expect(melding).toContainText(TEKST.onvolledigTitel);
    await expect(melding).toContainText(TEKST.bronLabel);
    await expect(page.getByText(TEKST.leeg)).toHaveCount(0);
    // De lijst is echt leeg (Fenna heeft geen zaken in Open Zaak): de melding is dan het enige wat de inwoner ziet.
    await expect(lopendePanel(page).locator(".denhaag-case-card")).toHaveCount(
      0,
    );
    neemWaar(
      info,
      "melding onvolledig met bron Vergunningen, geen 'geen zaken'",
    );
  });
});
