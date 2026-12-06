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
  type BrowserContext,
  type PlaywrightWorkerArgs,
} from "@playwright/test";
import {
  BOSRAND,
  SESSIE_COOKIE,
  WIJDEVELD,
  type Tenant,
} from "../support/omgeving";
import {
  cookieHeader,
  logInViaUi,
  sessieIngelogd,
  verzoek,
} from "../support/inloggen";
import { neemWaar, verwacht } from "../support/rapport";

// Cross-tenant-scenario's tegen de twee demo-tenants (#524 deel 2, #522): een sessie hoort bij precies één tenant, en wat de ene
// tenant heeft ingeschakeld, ziet de andere niet. Server-gedrag, dus één browser (project tenants); de login-test per browser staat
// in login.spec.ts. De verzoeken zonder browser gaan naar het IP-adres van de frontend-nginx met de `Host` van de tenant.

type Playwright = PlaywrightWorkerArgs["playwright"];

type Sessie = { cookie: string; xsrf: string };

/** Alle cookies van de tenant uit de browser (sessie en CSRF) en het CSRF-token voor de header: wat de SPA bij een GraphQL-verzoek meestuurt. */
const sessieVan = async (
  context: BrowserContext,
  tenant: Tenant,
): Promise<Sessie> => {
  const cookies = await context.cookies(tenant.origin);
  expect(
    cookies.find((c) => c.name === SESSIE_COOKIE),
    `${tenant.naam}: sessiecookie aanwezig`,
  ).toBeDefined();
  return {
    cookie: await cookieHeader(context, tenant),
    xsrf: cookies.find((c) => c.name === "__Host-XSRF-TOKEN")?.value ?? "",
  };
};

const sessie = async (playwright: Playwright, tenant: Tenant, van: Sessie) =>
  JSON.parse(
    (
      await verzoek(playwright, tenant.host, "/api/public/sessie", {
        cookie: van.cookie,
      })
    ).tekst,
  ) as { ingelogd: boolean };

const graphql = (
  playwright: Playwright,
  tenant: Tenant,
  van: Sessie,
  query: string,
) =>
  verzoek(playwright, tenant.host, "/graphql", {
    methode: "POST",
    cookie: van.cookie,
    headers: {
      "content-type": "application/json",
      origin: tenant.origin,
      "x-xsrf-token": van.xsrf,
    },
    data: { query },
  });

/** De foutcodes uit een GraphQL-antwoord (`extensions.code`); leeg als er geen fouten zijn. */
const codes = (tekst: string): string[] => {
  try {
    return (
      (JSON.parse(tekst) as { errors?: { extensions?: { code?: string } }[] })
        .errors ?? []
    ).map((e) => e.extensions?.code ?? "");
  } catch {
    return [];
  }
};

// Een query die een sessie vraagt en op beide tenants door de modulegate komt (haalcentraal-brp staat bij beide aan). De BRP-mock draait
// niet in de smoke-stack, dus met een geldige sessie komt er een koppelingsfout terug; wat telt is dat het geen UNAUTHENTICATED is.
const PERSOON = "{ getPersoonV2 { __typename } }";

const modules = async (playwright: Playwright, tenant: Tenant) =>
  (
    JSON.parse(
      (await verzoek(playwright, tenant.host, "/api/public/frontend")).tekst,
    ) as { modules: Record<string, { enabled: boolean }> }
  ).modules;

for (const [eigenaar, ander] of [
  [BOSRAND, WIJDEVELD],
  [WIJDEVELD, BOSRAND],
]) {
  test(`cookie: de sessie van ${eigenaar.naam} levert op ${ander.naam} niets op`, async ({
    browser,
    playwright,
  }, info) => {
    verwacht(
      info,
      `Het sessiecookie van ${eigenaar.naam} is host-only: de browser stuurt het niet naar ${ander.host}; ook handmatig meegestuurd geeft ${ander.naam} geen sessie en geen GraphQL-gegevens, terwijl het bij ${eigenaar.naam} zelf wel werkt`,
    );
    const context = await browser.newContext({ locale: "nl-NL" });
    const page = await context.newPage();
    try {
      await logInViaUi(page, eigenaar);
      const van = await sessieVan(context, eigenaar);

      // Controle dat de test niet leeg is: bij de eigen tenant werken het cookie en GraphQL.
      expect(
        (await sessie(playwright, eigenaar, van)).ingelogd,
        `${eigenaar.naam}: eigen cookie werkt`,
      ).toBe(true);
      const eigen = await graphql(playwright, eigenaar, van, PERSOON);
      expect(
        codes(eigen.tekst),
        `${eigenaar.naam}: GraphQL met de eigen sessie is geauthenticeerd`,
      ).not.toContain("UNAUTHENTICATED");

      // De browser stuurt het cookie niet naar de andere host.
      expect(
        await cookieHeader(context, ander),
        "de browser heeft geen cookies voor de andere host",
      ).not.toContain(SESSIE_COOKIE);
      expect(
        await sessieIngelogd(context, ander),
        `${ander.naam}: geen sessie via de browser`,
      ).toBe(false);

      // Handmatig meegestuurd (een gekopieerd cookie): de andere tenant kent de sessie niet.
      expect(
        (await sessie(playwright, ander, van)).ingelogd,
        `${ander.naam}: gekopieerd cookie geeft geen sessie`,
      ).toBe(false);
      const gegevens = await graphql(playwright, ander, van, PERSOON);
      expect(
        codes(gegevens.tekst),
        `${ander.naam}: GraphQL met het gekopieerde cookie is niet geauthenticeerd`,
      ).toContain("UNAUTHENTICATED");
      neemWaar(
        info,
        `eigen tenant: ingelogd, GraphQL ${codes(eigen.tekst).join(",") || "ok"}; ${ander.naam}: ingelogd=false, GraphQL ${codes(gegevens.tekst).join(",")}`,
      );
    } finally {
      await context.close();
    }
  });
}

test("sessies: beide tenants in één browser naast elkaar, elke sessie hoort bij zijn eigen host", async ({
  browser,
  playwright,
}, info) => {
  verwacht(
    info,
    "Na een login bij beide tenants in dezelfde browser heeft elke host zijn eigen sessiecookie; elk cookie werkt alleen op zijn eigen tenant",
  );
  const context = await browser.newContext({ locale: "nl-NL" });
  try {
    await logInViaUi(await context.newPage(), BOSRAND);
    await logInViaUi(await context.newPage(), WIJDEVELD);
    const bosrand = await sessieVan(context, BOSRAND);
    const wijdeveld = await sessieVan(context, WIJDEVELD);
    expect(bosrand.cookie).not.toBe(wijdeveld.cookie);
    expect((await sessie(playwright, BOSRAND, bosrand)).ingelogd).toBe(true);
    expect((await sessie(playwright, WIJDEVELD, wijdeveld)).ingelogd).toBe(
      true,
    );
    expect(
      (await sessie(playwright, BOSRAND, wijdeveld)).ingelogd,
      "het cookie van Het Wijde Veld werkt niet op De Bosrand",
    ).toBe(false);
    expect(
      (await sessie(playwright, WIJDEVELD, bosrand)).ingelogd,
      "het cookie van De Bosrand werkt niet op Het Wijde Veld",
    ).toBe(false);
    neemWaar(
      info,
      "twee sessies naast elkaar, kruislings gebruik geeft ingelogd=false",
    );
  } finally {
    await context.close();
  }
});

test("modules: de modulelijst voor het menu verschilt per tenant", async ({
  playwright,
}, info) => {
  verwacht(
    info,
    "De Bosrand heeft taak en openklant aan; Het Wijde Veld heeft alleen haalcentraal-brp aan, de rest uit",
  );
  const bosrand = await modules(playwright, BOSRAND);
  const wijdeveld = await modules(playwright, WIJDEVELD);
  expect(bosrand["taak"]?.enabled, "De Bosrand: taak aan").toBe(true);
  expect(bosrand["openklant"]?.enabled, "De Bosrand: openklant aan").toBe(true);
  expect(wijdeveld["taak"]?.enabled, "Het Wijde Veld: taak uit").toBe(false);
  expect(wijdeveld["openklant"]?.enabled, "Het Wijde Veld: openklant uit").toBe(
    false,
  );
  expect(
    wijdeveld["haalcentraal-brp"]?.enabled,
    "Het Wijde Veld: haalcentraal-brp aan",
  ).toBe(true);
  const aan = (m: typeof wijdeveld) =>
    Object.entries(m)
      .filter(([, v]) => v.enabled)
      .map(([k]) => k)
      .sort();
  expect(aan(wijdeveld)).toEqual(["haalcentraal-brp"]);
  neemWaar(
    info,
    `De Bosrand aan: ${aan(bosrand).join(", ")}; Het Wijde Veld aan: ${aan(wijdeveld).join(", ")}`,
  );
});

// Het menu volgt de modulelijst (#666): een item met een module verdwijnt als die module voor de tenant uit staat. "Mijn gegevens"
// hoort bij de kern en staat er altijd; het is het ankerpunt dat het menu geladen is, zodat "geen Mijn taken" niet vanzelf slaagt.
test("menu: een uitgeschakelde module staat niet in het menu van de SPA", async ({
  browser,
}, info) => {
  verwacht(
    info,
    "Het menu van De Bosrand bevat 'Mijn taken' (taak is aan); dat van Het Wijde Veld niet (taak is uit)",
  );
  for (const [tenant, takenZichtbaar] of [
    [BOSRAND, 1],
    [WIJDEVELD, 0],
  ] as const) {
    const context = await browser.newContext({ locale: "nl-NL" });
    try {
      const page = await context.newPage();
      await logInViaUi(page, tenant);
      const menu = page.getByRole("navigation");
      await expect(
        menu.getByRole("link", { name: "Mijn gegevens" }).first(),
      ).toBeVisible();
      await expect(menu.getByRole("link", { name: "Mijn taken" })).toHaveCount(
        takenZichtbaar,
      );
    } finally {
      await context.close();
    }
  }
  neemWaar(
    info,
    "De Bosrand toont 'Mijn taken', Het Wijde Veld niet; 'Mijn gegevens' staat bij beide",
  );
});

test("route: een uitgeschakelde module is voor de tenant onbereikbaar, ook met een geldige sessie", async ({
  browser,
  playwright,
}, info) => {
  verwacht(
    info,
    "Met een geldige sessie geeft de taak-query op Het Wijde Veld (module uit) een gate-weigering; op De Bosrand (module aan) gaat dezelfde query de gate door",
  );
  const query =
    '{ getFormDefinitionByTaskId(taskId: "00000000-0000-0000-0000-000000000000") { __typename } }';
  const context = await browser.newContext({ locale: "nl-NL" });
  try {
    const page = await context.newPage();
    await logInViaUi(page, WIJDEVELD);
    const wijdeveld = await graphql(
      playwright,
      WIJDEVELD,
      await sessieVan(context, WIJDEVELD),
      query,
    );
    await logInViaUi(page, BOSRAND);
    const bosrand = await graphql(
      playwright,
      BOSRAND,
      await sessieVan(context, BOSRAND),
      query,
    );
    neemWaar(
      info,
      `Het Wijde Veld: ${wijdeveld.status} ${wijdeveld.tekst.slice(0, 200)}; De Bosrand: ${bosrand.status} ${bosrand.tekst.slice(0, 200)}`,
    );
    expect(
      codes(wijdeveld.tekst),
      "Het Wijde Veld: de gate weigert de taakmodule",
    ).toContain("MODULE_NOT_AVAILABLE");
    expect(wijdeveld.tekst).toContain("taak");
    expect(
      codes(bosrand.tekst),
      "De Bosrand: dezelfde query komt door de gate",
    ).not.toContain("MODULE_NOT_AVAILABLE");
  } finally {
    await context.close();
  }
});
