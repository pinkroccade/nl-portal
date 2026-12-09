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
  type BrowserContext,
  type Page,
  type PlaywrightWorkerArgs,
} from "@playwright/test";
import { FRONTEND_ADRES, GEBRUIKER, WACHTWOORD, type Tenant } from "./omgeving";

/**
 * De demo-tenants hebben meer dan één inlogmiddel: de SPA toont dan de inlogpagina, met gebruikersnaam en wachtwoord als platte
 * link onder de kaarten. Deze stap kiest die link; daarna staat de browser op het formulier van Keycloak.
 */
export async function kiesGebruikersnaam(page: Page): Promise<void> {
  await page
    .getByRole("link", { name: "Inloggen met gebruikersnaam en wachtwoord" })
    .click();
}

/**
 * Inloggen zoals een burger: de SPA van de tenant opent de inlogpagina, de burger kiest gebruikersnaam en wachtwoord, en na het
 * wachtwoord brengt de callback van de BFF de browser via de tussenpagina (`meta refresh`) terug in de SPA.
 */
export async function logInViaUi(page: Page, tenant: Tenant): Promise<void> {
  await page.goto(`${tenant.origin}/`);
  await kiesGebruikersnaam(page);
  await page.locator("#username").fill(GEBRUIKER);
  await page.locator("#password").fill(WACHTWOORD);
  await page.locator("#kc-login").click();
  await expect
    .poll(() => sessieIngelogd(page.context(), tenant), {
      message: `na de login heeft ${tenant.naam} een sessie`,
      timeout: 20_000,
    })
    .toBe(true);
}

/** De kop van de DigiD-kaart op de inlogpagina (i18n-sleutel `auth.login.kaart.digid`). */
export const DIGID_KAART = "Inloggen met DigiD";

/**
 * Inloggen als een van de testpersonen van de DigiD-simulator (realm `digid-sim`; zie docker-compose/README.md): de burger kiest
 * op de inlogpagina de DigiD-kaart en vult op het formulier van de simulator gebruikersnaam en wachtwoord in. De namen van de
 * testpersonen staan in de README van docker-compose; het wachtwoord is de gebruikersnaam zelf.
 */
export async function logInAlsPersoon(
  page: Page,
  tenant: Tenant,
  gebruikersnaam: string,
): Promise<void> {
  await page.goto(`${tenant.origin}/`);
  const kaart = page.getByRole("region", { name: DIGID_KAART });
  await expect(kaart).toBeVisible();
  await kaart.getByRole("button", { name: "Inloggen" }).click();
  await page.locator("#username").fill(gebruikersnaam);
  await page.locator("#password").fill(gebruikersnaam);
  await page.locator("#kc-login").click();
  await expect
    .poll(() => sessieIngelogd(page.context(), tenant), {
      message: `na de login heeft ${gebruikersnaam} een sessie bij ${tenant.naam}`,
      timeout: 20_000,
    })
    .toBe(true);
}

type Verzoek = {
  methode?: "GET" | "POST";
  cookie?: string;
  headers?: Record<string, string>;
  data?: unknown;
};
export type Antwoord = {
  status: number;
  headers: Record<string, string>;
  tekst: string;
};

/**
 * Een verzoek aan de frontend-nginx met de `Host` van een tenant (of van een willekeurige host), zoals een browser het zou sturen.
 * De verbinding gaat naar het IP-adres: de *.localhost-namen hoeven dus niet te resolven in Node. Het cookie geef je zelf mee; zo
 * is precies te sturen welke sessie bij welke tenant terechtkomt. Redirects worden niet gevolgd.
 */
export async function verzoek(
  playwright: PlaywrightWorkerArgs["playwright"],
  host: string,
  pad: string,
  opties: Verzoek = {},
): Promise<Antwoord> {
  const context = await playwright.request.newContext({
    baseURL: `http://${FRONTEND_ADRES}`,
    maxRedirects: 0,
  });
  try {
    const headers = {
      host,
      ...(opties.cookie ? { cookie: opties.cookie } : {}),
      ...opties.headers,
    };
    const antwoord = await context.fetch(pad, {
      method: opties.methode ?? "GET",
      headers,
      data: opties.data,
      failOnStatusCode: false,
    });
    return {
      status: antwoord.status(),
      headers: antwoord.headers(),
      tekst: await antwoord.text(),
    };
  } finally {
    await context.dispose();
  }
}

/** Het `Cookie`-headerveld met de cookies die de browser voor de tenant heeft. */
export async function cookieHeader(
  context: BrowserContext,
  tenant: Tenant,
): Promise<string> {
  return (await context.cookies(tenant.origin))
    .map((c) => `${c.name}=${c.value}`)
    .join("; ");
}

/** Wat het sessie-endpoint van de tenant zegt bij de cookies van de browsercontext. */
export async function sessieIngelogd(
  context: BrowserContext,
  tenant: Tenant,
): Promise<boolean> {
  const antwoord = await context.request.get(
    `http://${FRONTEND_ADRES}/api/public/sessie`,
    {
      headers: {
        host: tenant.host,
        cookie: await cookieHeader(context, tenant),
      },
    },
  );
  return ((await antwoord.json()) as { ingelogd: boolean }).ingelogd;
}
