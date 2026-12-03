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
import { TENANTS } from "../support/omgeving";
import { logInViaUi, sessieIngelogd } from "../support/inloggen";
import {
  beeindigKeycloakSessies,
  keycloakSessieIds,
} from "../support/keycloak";
import { neemWaar, verwacht } from "../support/rapport";

// Uitloggen beëindigt de sessie aan beide kanten (#524 deel 2, #523): de portaalsessie in Redis én de Keycloak-sessie, zodat een
// volgende login om een wachtwoord vraagt. En andersom: beëindigt Keycloak de sessie (beheerder, ander inlogpunt), dan stuurt het
// back-channel logout en eindigt ook de portaalsessie.
for (const tenant of TENANTS) {
  test(`uitloggen: bij ${tenant.naam} eindigt ook de Keycloak-sessie`, async ({
    browser,
  }, info) => {
    verwacht(
      info,
      `Na Uitloggen in de SPA is de portaalsessie van ${tenant.naam} weg, heeft de gebruiker geen Keycloak-sessie meer in realm ${tenant.realm} en vraagt een nieuwe login om het wachtwoord`,
    );
    const context = await browser.newContext({ locale: "nl-NL" });
    try {
      const page = await context.newPage();
      const eerder = await keycloakSessieIds(tenant.realm);
      await logInViaUi(page, tenant);
      const nieuw = (await keycloakSessieIds(tenant.realm)).filter(
        (id) => !eerder.includes(id),
      );
      expect(nieuw, "de login maakt precies één Keycloak-sessie").toHaveLength(
        1,
      );

      // Het gebruikersmenu (de knop met de naam van de gebruiker) bevat Uitloggen; dat is een POST met CSRF-token naar de BFF.
      await page.getByRole("button", { name: "Welkom" }).click();
      await page.getByText("Uitloggen", { exact: true }).click();

      // Na het uitloggen is er geen portaalsessie meer en stuurt de SPA (één inlogmiddel) opnieuw naar het inlogformulier.
      await expect(page.locator("#username")).toBeVisible();
      expect(
        await sessieIngelogd(context, tenant),
        "de portaalsessie is beëindigd",
      ).toBe(false);
      await expect
        .poll(
          async () =>
            (await keycloakSessieIds(tenant.realm)).includes(nieuw[0]),
          {
            message: "de Keycloak-sessie van deze login is beëindigd",
            timeout: 10_000,
          },
        )
        .toBe(false);
      neemWaar(
        info,
        `portaalsessie weg; Keycloak-sessie ${nieuw[0].slice(0, 8)} in realm ${tenant.realm} beëindigd; inlogformulier getoond`,
      );
    } finally {
      await context.close();
    }
  });
}

// Keycloak stuurt het logout-token naar https://<eerste domein van de tenant>/api/public/backchannel-logout. In de quickstart-compose
// kan de Keycloak-container dat adres niet bereiken: debosrand.localhost:3000 is daar zijn eigen loopback (de poort is alleen op de host
// gepubliceerd). Keycloak logt "KC-SERVICES0057: Logout for client nl-portal-backend failed ... Connection refused". Haal fixme weg
// zodra de compose de tenanthosts vanuit Keycloak bereikbaar maakt; de back-channel-ontvanger zelf is getoetst in BackchannelLogoutTest.
test("uitloggen: een sessie die Keycloak beëindigt, beëindigt via back-channel logout ook de portaalsessie", async ({
  browser,
}, info) => {
  const tenant = TENANTS[0];
  verwacht(
    info,
    `Beëindigt een beheerder de Keycloak-sessie van de gebruiker, dan is de portaalsessie van ${tenant.naam} kort daarna ook weg (back-channel logout, #523)`,
  );
  test.fixme(
    true,
    "De Keycloak-container bereikt het tenantadres van de back-channel logout niet in de quickstart-compose (Connection refused op debosrand.localhost:3000)",
  );
  const context = await browser.newContext({ locale: "nl-NL" });
  try {
    await logInViaUi(await context.newPage(), tenant);
    expect(
      await sessieIngelogd(context, tenant),
      "ingelogd voor de beheerhandeling",
    ).toBe(true);

    await beeindigKeycloakSessies(tenant.realm);

    await expect
      .poll(() => sessieIngelogd(context, tenant), {
        message: "de portaalsessie eindigt na back-channel logout",
        timeout: 15_000,
      })
      .toBe(false);
    neemWaar(
      info,
      "Keycloak-sessies beëindigd via de admin-API; portaalsessie daarna ingelogd=false",
    );
  } finally {
    await context.close();
  }
});
