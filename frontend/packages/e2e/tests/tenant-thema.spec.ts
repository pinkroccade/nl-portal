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
import {
  expect,
  test,
  type Page,
  type PlaywrightWorkerArgs,
} from "@playwright/test";
import { BOSRAND, WIJDEVELD, type Tenant } from "../support/omgeving";
import { verzoek } from "../support/inloggen";
import { neemWaar, verwacht } from "../support/rapport";

// Het thema van de tenant op de publieke inlogpagina (#915, vervolg op #895): stylesheet, logo, favicon (#1396) en themaklasse komen uit
// `GET /api/public/frontend` voor de host, vóór er een sessie is. Zonder ingelogde sessie, dus één browser (project tenants).
// De Bosrand en Het Wijde Veld hebben in docker-compose/imports/tenants elk een eigen `thema.stijl`, `thema.logo` en `thema.favicon`.
// De themaklasse is geen tenantinstelling maar een globale property (`nlportal.frontend.properties.themeClass`): beide tenants
// krijgen dezelfde waarde. Het scenario toetst daarom dat de klasse uit de configuratie van de eigen host op `html` staat en
// dat er geen themaklasse van de andere tenant bijkomt.

type Playwright = PlaywrightWorkerArgs["playwright"];

type Frontend = {
  theme: { logo?: string; favicon?: string; style?: string };
  properties: { themeClass?: string };
};

const frontend = async (playwright: Playwright, tenant: Tenant) =>
  JSON.parse(
    (await verzoek(playwright, tenant.host, "/api/public/frontend")).tekst,
  ) as Frontend;

const APPNAAM = "NL Portal App";
const kopLink = (page: Page) => page.getByRole("link", { name: APPNAAM });

test("thema: stijl, logo en themaklasse op /inloggen horen bij de eigen tenant en lekken niet", async ({
  browser,
  playwright,
}, info) => {
  verwacht(
    info,
    "Op /inloggen van De Bosrand en Het Wijde Veld (zonder sessie) staat <style id=nl-portal-frontend-theme> gelijk aan theme.style van de eigen host, staat er één <link rel=icon> met href gelijk aan theme.favicon van de eigen host, toont de kop theme.logo van de eigen host (alt leeg, link met aria-label) en staat de themaklasse uit de configuratie op html; niets daarvan is van de andere tenant",
  );
  const configs = {
    [BOSRAND.sleutel]: await frontend(playwright, BOSRAND),
    [WIJDEVELD.sleutel]: await frontend(playwright, WIJDEVELD),
  };
  const bos = configs[BOSRAND.sleutel];
  const wijde = configs[WIJDEVELD.sleutel];
  expect(bos.theme.style, "De Bosrand heeft een eigen stijl").toBeTruthy();
  expect(
    wijde.theme.style,
    "Het Wijde Veld heeft een eigen stijl",
  ).toBeTruthy();
  expect(bos.theme.style, "de stijlen verschillen").not.toBe(wijde.theme.style);
  expect(bos.theme.logo, "De Bosrand heeft een eigen logo").toBeTruthy();
  expect(wijde.theme.logo, "Het Wijde Veld heeft een eigen logo").toBeTruthy();
  expect(bos.theme.logo, "de logo's verschillen").not.toBe(wijde.theme.logo);
  expect(bos.theme.favicon, "De Bosrand heeft een eigen favicon").toBeTruthy();
  expect(
    wijde.theme.favicon,
    "Het Wijde Veld heeft een eigen favicon",
  ).toBeTruthy();
  expect(bos.theme.favicon, "de favicons verschillen").not.toBe(
    wijde.theme.favicon,
  );

  const waarnemingen: string[] = [];
  for (const [tenant, ander] of [
    [BOSRAND, WIJDEVELD],
    [WIJDEVELD, BOSRAND],
  ]) {
    const eigen = configs[tenant.sleutel];
    const ofwel = configs[ander.sleutel];
    const context = await browser.newContext({ locale: "nl-NL" });
    try {
      const page = await context.newPage();
      await page.goto(`${tenant.origin}/inloggen`);
      const link = kopLink(page);
      await expect(link, `${tenant.naam}: kop met logolink`).toBeVisible();

      // Stylesheet: precies één themastijl, gelijk aan die van de eigen host en anders dan die van de andere.
      const stijl = page.locator("style#nl-portal-frontend-theme");
      await expect(stijl, `${tenant.naam}: één themastijl`).toHaveCount(1);
      const tekst = await stijl.textContent();
      expect(tekst, `${tenant.naam}: stijl gelijk aan theme.style`).toBe(
        eigen.theme.style,
      );
      expect(tekst, `${tenant.naam}: niet de stijl van ${ander.naam}`).not.toBe(
        ofwel.theme.style,
      );

      // Logo: decoratief (alt leeg), de link heeft een toegankelijke naam, de src is het eigen logo en nooit dat van de ander.
      const logo = link.locator("img");
      await expect(logo, `${tenant.naam}: logo in de kop`).toHaveAttribute(
        "src",
        eigen.theme.logo!,
      );
      await expect(logo, `${tenant.naam}: logo is decoratief`).toHaveAttribute(
        "alt",
        "",
      );
      await expect(
        link,
        `${tenant.naam}: link heeft aria-label`,
      ).toHaveAttribute("aria-label", APPNAAM);
      const bronnen = await page
        .locator("img")
        .evaluateAll((imgs) => imgs.map((i) => i.getAttribute("src")));
      expect(
        bronnen,
        `${tenant.naam}: het logo van ${ander.naam} staat nergens`,
      ).not.toContain(ofwel.theme.logo);

      // Favicon: precies één icon-element, met de favicon van de eigen host en nooit die van de ander.
      const icoon = page.locator("link[rel='icon']");
      await expect(icoon, `${tenant.naam}: één favicon-element`).toHaveCount(1);
      await expect(
        icoon,
        `${tenant.naam}: favicon is theme.favicon`,
      ).toHaveAttribute("href", eigen.theme.favicon!);
      const iconen = await page
        .locator("link[rel~='icon']")
        .evaluateAll((links) => links.map((l) => l.getAttribute("href")));
      expect(
        iconen,
        `${tenant.naam}: de favicon van ${ander.naam} staat nergens`,
      ).not.toContain(ofwel.theme.favicon);

      // Themaklasse: die uit de configuratie van de eigen host staat op html, die van de andere tenant komt er niet bij.
      const klassen = await page.evaluate(() => [
        ...document.documentElement.classList,
      ]);
      const eigenKlasse = eigen.properties.themeClass;
      const andereKlasse = ofwel.properties.themeClass;
      if (eigenKlasse) expect(klassen).toContain(eigenKlasse);
      if (andereKlasse && andereKlasse !== eigenKlasse)
        expect(klassen).not.toContain(andereKlasse);
      waarnemingen.push(
        `${tenant.naam}: stijl ${tekst?.length} tekens, logo ${eigen.theme.logo?.slice(0, 40)}, html-klassen [${klassen.join(" ")}]`,
      );
    } finally {
      await context.close();
    }
  }
  neemWaar(info, waarnemingen.join("; "));
});

test("thema: een tenant zonder logo toont de terugval zonder fout", async ({
  browser,
  playwright,
}, info) => {
  verwacht(
    info,
    "Met theme.logo en theme.favicon leeg in de configuratie toont de kop het standaardlogo (alt leeg) in plaats van het tenantlogo en houdt het tabblad de standaardfavicon uit index.html (één <link rel=icon>), zonder foutscherm of paginafout",
  );
  const eigen = await frontend(playwright, BOSRAND);
  const context = await browser.newContext({ locale: "nl-NL" });
  try {
    const page = await context.newPage();
    const fouten: string[] = [];
    page.on("pageerror", (fout) => fouten.push(fout.message));
    await page.route("**/api/public/frontend", async (route) => {
      const antwoord = await route.fetch();
      const json = (await antwoord.json()) as Frontend;
      json.theme.logo = "";
      json.theme.favicon = "";
      await route.fulfill({ response: antwoord, json });
    });
    await page.goto(`${BOSRAND.origin}/inloggen`);
    const logo = kopLink(page).locator("img");
    await expect(logo, "terugvallogo in de kop").toBeVisible();
    await expect(logo).toHaveAttribute("alt", "");
    await expect(logo).not.toHaveAttribute("src", eigen.theme.logo!);
    expect(
      await logo.evaluate((i: HTMLImageElement) => i.naturalWidth),
      "het terugvallogo is geladen",
    ).toBeGreaterThan(0);
    const icoon = page.locator("link[rel='icon']");
    await expect(icoon, "één favicon-element").toHaveCount(1);
    await expect(icoon, "standaardfavicon uit index.html").toHaveAttribute(
      "href",
      /favicon-196\.png$/,
    );
    await expect(page.getByRole("alert")).toHaveCount(0);
    expect(fouten, "geen paginafouten").toEqual([]);
    neemWaar(
      info,
      "terugvallogo en standaardfavicon getoond, geen alert, geen paginafouten",
    );
  } finally {
    await context.close();
  }
});

test("thema: een mislukte configuratie-ophaling toont het foutscherm met een werkende herhaalknop", async ({
  browser,
}, info) => {
  verwacht(
    info,
    "Faalt GET /api/public/frontend (HTTP 500), dan toont /inloggen een foutscherm met role=alert; na 'Opnieuw proberen' met een werkende backend verschijnt de inlogpagina met de kop",
  );
  const context = await browser.newContext({ locale: "nl-NL" });
  try {
    const page = await context.newPage();
    const kapot = (route: import("@playwright/test").Route) =>
      route.fulfill({ status: 500, body: "stuk" });
    await page.route("**/api/public/frontend", kapot);
    await page.goto(`${BOSRAND.origin}/inloggen`);
    await expect(
      page.getByRole("alert"),
      "foutscherm na mislukte configuratie",
    ).toBeVisible({ timeout: 30_000 });
    await expect(kopLink(page)).toHaveCount(0);

    await page.unroute("**/api/public/frontend", kapot);
    await page.getByRole("button", { name: "Opnieuw proberen" }).click();
    await expect(
      kopLink(page),
      "na herhalen: de inlogpagina met kop",
    ).toBeVisible();
    await expect(page.getByRole("alert")).toHaveCount(0);
    neemWaar(info, "500 gaf een alert; na Opnieuw proberen verscheen de kop");
  } finally {
    await context.close();
  }
});
