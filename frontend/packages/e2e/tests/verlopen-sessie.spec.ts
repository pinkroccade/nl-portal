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
import { kiesGebruikersnaam, logInViaUi } from "../support/inloggen";
import {
  GEBRUIKER,
  SESSIE_COOKIE,
  TENANTS,
  WACHTWOORD,
} from "../support/omgeving";
import { neemWaar, verwacht } from "../support/rapport";

// Een verlopen sessie (#892, #897): de BFF antwoordt 401, de SPA haalt `/api/public/sessie` opnieuw op, toont de inlogpagina met de
// verlopen-melding en de inlogmiddelen van de tenant, en na opnieuw inloggen staat de burger weer op de pagina waar hij was (returnTo).
// Verlopen is hier nagebootst door het sessiecookie uit de browsercontext te wissen: de BFF ziet dan een anonieme aanroep en
// antwoordt 401, precies als bij een sessie die in Redis is verlopen. De sessie in Redis zelf verwijderen vraagt toegang tot de
// Redis van de stack (niet publiek ontsloten); voor de keten in de browser maakt het verschil niet uit.
for (const tenant of TENANTS) {
  test(`verlopen sessie: bij ${tenant.naam} toont een 401 de inlogpagina en brengt opnieuw inloggen terug op dezelfde pagina`, async ({
    browser,
  }, info) => {
    verwacht(
      info,
      `Na het wissen van ${SESSIE_COOKIE} en een actie die de BFF aanroept toont ${tenant.naam} de melding dat de sessie is verlopen en de inlogmiddelen; opnieuw inloggen brengt de burger terug op /account`,
    );
    const context = await browser.newContext({ locale: "nl-NL" });
    try {
      const page = await context.newPage();
      await logInViaUi(page, tenant);
      await expect(page.getByRole("heading", { name: "Welkom" })).toBeVisible();

      // Sessie laten verlopen terwijl de SPA openstaat.
      await context.clearCookies({ name: SESSIE_COOKIE });

      // Een actie die de BFF aanroept: doorklikken naar Mijn gegevens (client-side navigatie, geen herlaadbeurt).
      await page.getByRole("link", { name: "Mijn gegevens" }).first().click();

      // Wacht op de verlopen-melding zelf, niet op "de" alert: zolang de SPA de verlopen sessie nog niet heeft opgemerkt, staan
      // op de pagina de koppelingsfouten van de blokken (op de smoke-stack zijn de bronnen niet bereikbaar, #1227). Een locator op
      // alleen de rol levert dan twee elementen en faalt direct op strict mode, zonder te wachten tot de melding verschijnt.
      await expect(
        page.getByRole("alert").filter({
          hasText: "Uw sessie is verlopen. Log opnieuw in om verder te gaan.",
        }),
      ).toBeVisible();
      await expect(
        page.getByRole("heading", { name: "Inloggen", level: 1 }),
      ).toBeVisible();
      // De inlogmiddelen van de tenant: DigiD als kaart, gebruikersnaam en wachtwoord als link.
      await expect(
        page.getByRole("heading", { name: "Inloggen met DigiD" }),
      ).toBeVisible();
      await expect(
        page.getByRole("link", {
          name: "Inloggen met gebruikersnaam en wachtwoord",
        }),
      ).toBeVisible();

      // Opnieuw inloggen: de burger komt terug op de pagina waar de sessie verliep. Alleen het portaalcookie is gewist; de
      // Keycloak-sessie leeft nog, dus vraagt Keycloak (prompt=login) om opnieuw te authenticeren met de gebruikersnaam al
      // ingevuld en zonder invoerveld daarvoor. Alleen het wachtwoord is dan nodig.
      await kiesGebruikersnaam(page);
      const wachtwoord = page.locator("#password");
      await expect(wachtwoord).toBeVisible();
      const gebruikersnaam = page.locator("input#username");
      if (
        (await gebruikersnaam.count()) > 0 &&
        (await gebruikersnaam.isEditable())
      ) {
        await gebruikersnaam.fill(GEBRUIKER);
      }
      await wachtwoord.fill(WACHTWOORD);
      await page.locator("#kc-login").click();
      await expect(
        page.getByRole("heading", { name: "Mijn gegevens", level: 1 }),
      ).toBeVisible();
      expect(new URL(page.url()).pathname, "terug op dezelfde pagina").toBe(
        "/account",
      );
      neemWaar(
        info,
        `sessiecookie gewist; verlopen-melding en inlogmiddelen (DigiD-kaart, gebruikersnaam-link) getoond; na opnieuw inloggen terug op ${new URL(page.url()).pathname}`,
      );
    } finally {
      await context.close();
    }
  });
}
