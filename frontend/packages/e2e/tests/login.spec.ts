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
import { expect, test } from "@playwright/test";
import { kiesGebruikersnaam } from "../support/inloggen";
import {
  GEBRUIKER,
  KEYCLOAK,
  SESSIE_COOKIE,
  TENANTS,
  WACHTWOORD,
} from "../support/omgeving";
import { neemWaar, verwacht } from "../support/rapport";

// Inloggen per tenant in Chromium, Firefox en WebKit (projecten login-*, zie playwright.config.ts). De login is de enige plek waar
// de browser ertoe doet: het sessiecookie is `__Host-Http-NLP; Secure; HttpOnly; SameSite=Strict` en de callback van de BFF is een
// tussenpagina (`meta refresh`) in plaats van een redirect, juist omdat een Strict-cookie niet meegaat op een redirect die uit een
// cross-site-navigatie (Keycloak) volgt. Het protocol is al getoetst in keycloak/integratietest; dit toetst wat de browser ervan maakt.
for (const tenant of TENANTS) {
  test(`login: burger logt in bij ${tenant.naam}, ziet het overzicht en het Strict-cookie gaat mee na de tussenpagina`, async ({
    page,
    browserName,
  }, info) => {
    // WebKit verstuurt Secure-cookies niet over http, ook niet naar *.localhost (getoetst met Playwright WebKit 27 op Windows en op
    // Linux/Ubuntu 24.04): het XSRF-cookie en het flowcookie van de BFF bereiken de backend niet, en de callback eindigt in
    // /?inloggen=mislukt. De quickstart praat http; WebKit vraagt om https voor de stack. De test blijft draaien als verwachte mislukking:
    // zodra de quickstart https biedt (of WebKit dit verandert), meldt Playwright "unexpectedly passed" en haal je deze regel weg.
    test.fail(
      browserName === "webkit",
      "WebKit stuurt Secure-cookies (__Host-*) niet over http: de login op de http-quickstart kan daar niet slagen; vergt https voor de stack",
    );
    verwacht(
      info,
      `${browserName}: de login gaat via realm ${tenant.realm}; de callback levert een tussenpagina (200) waarna de pagina zelf doorstuurt (meta refresh); het volgende document-verzoek stuurt het ${SESSIE_COOKIE}-cookie mee (SameSite=Strict, HttpOnly, Secure); het overzicht van ${tenant.naam} verschijnt`,
    );

    // Alle document-navigaties met hun cookie-header, in volgorde van verzoek.
    const navigaties: {
      url: string;
      viaRedirect: boolean;
      cookie: Promise<string | undefined>;
    }[] = [];
    page.on("request", (verzoek) => {
      if (verzoek.isNavigationRequest())
        navigaties.push({
          url: verzoek.url(),
          viaRedirect: verzoek.redirectedFrom() !== null,
          cookie: verzoek.allHeaders().then((h) => h["cookie"]),
        });
    });
    const callbacks: { status: number; soort: string }[] = [];
    page.on("response", (antwoord) => {
      if (antwoord.url().startsWith(`${tenant.origin}/login/oauth2/code/`))
        callbacks.push({
          status: antwoord.status(),
          soort: antwoord.headers()["content-type"] ?? "",
        });
    });

    await page.goto(`${tenant.origin}/`);
    // De inlogpagina toont de gebruikersnaam-link; die leidt naar Keycloak, in het realm van deze tenant.
    await kiesGebruikersnaam(page);
    await expect(page.locator("#username")).toBeVisible();
    expect(
      page.url().startsWith(`${KEYCLOAK}/realms/${tenant.realm}/`),
      `het inlogformulier staat in realm ${tenant.realm}: ${page.url().split("?")[0]}`,
    ).toBe(true);
    await page.locator("#username").fill(GEBRUIKER);
    await page.locator("#password").fill(WACHTWOORD);
    await page.locator("#kc-login").click();

    // Het overzicht van de tenant. "Mijn gegevens" hoort bij de kern en staat bij elke tenant in het menu; een module-item zoals
    // "Mijn taken" verdwijnt bij een tenant zonder die module (#666, getoetst in tenants.spec.ts).
    // WebKit faalt hier verwacht (zie test.fail hierboven): de callback eindigt in /?inloggen=mislukt en "Welkom" komt nooit.
    // Een korte wachttijd houdt de verwachte mislukking snel; slaagt hij toch, dan meldt Playwright "unexpectedly passed".
    await expect(page.getByRole("heading", { name: "Welkom" })).toBeVisible({
      timeout: browserName === "webkit" ? 5_000 : undefined,
    });
    await expect(
      page.getByRole("link", { name: "Mijn gegevens" }).first(),
    ).toBeVisible();
    expect(page.url()).toBe(`${tenant.origin}/`);

    // De callback gaf een HTML-tussenpagina (200, geen redirect); de browser vervolgde zelf naar `/` (meta refresh).
    expect(callbacks, "de callback van de BFF is aangeroepen").toHaveLength(1);
    expect(
      callbacks[0].status,
      "de callback antwoordt 200 (tussenpagina), geen redirect",
    ).toBe(200);
    expect(callbacks[0].soort).toContain("text/html");

    // Het sessiecookie: Strict, HttpOnly en Secure, alleen voor deze host.
    const cookie = (await page.context().cookies(tenant.origin)).find(
      (c) => c.name === SESSIE_COOKIE,
    );
    expect(cookie, `cookie ${SESSIE_COOKIE} staat in de browser`).toBeDefined();
    expect(cookie).toMatchObject({
      httpOnly: true,
      secure: true,
      sameSite: "Strict",
      path: "/",
    });

    // Het document-verzoek direct na de callback (de tussenpagina stuurt door naar `/`) draagt het cookie al: de Strict-sessie
    // werkt dus ook na de cross-site-navigatie van Keycloak naar het portaal.
    const naCallback = navigaties
      .slice(
        navigaties.findIndex((n) =>
          n.url.startsWith(`${tenant.origin}/login/oauth2/code/`),
        ) + 1,
      )
      .find((n) => n.url === `${tenant.origin}/`);
    expect(naCallback, "na de callback laadt de browser `/`").toBeDefined();
    expect(
      naCallback!.viaRedirect,
      "de stap naar `/` is een door de pagina zelf gestarte navigatie (meta refresh), geen redirect",
    ).toBe(false);
    expect(
      await naCallback!.cookie,
      "het verzoek na de tussenpagina stuurt het sessiecookie mee",
    ).toContain(`${SESSIE_COOKIE}=`);

    neemWaar(
      info,
      `realm ${tenant.realm}; callback = tussenpagina (200) met door de pagina gestarte navigatie; ${SESSIE_COOKIE} = Strict+HttpOnly+Secure en meegestuurd op het verzoek na de tussenpagina; overzicht zichtbaar in ${browserName}`,
    );
  });
}
