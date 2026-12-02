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
import { defineConfig, devices } from "@playwright/test";
import { FRONTEND_ADRES } from "./support/omgeving";

// De suite draait tegen de quickstart-stack die `mise run smoke:stack` opzet (zie mise run e2e:test); de stack zelf starten we hier
// bewust niet: er is één stackstart voor smoke-poort en e2e. De tenant volgt uit de hostnaam (*.localhost), dus de verbinding
// gaat altijd naar de frontend-nginx op FRONTEND_ADRES.
//
// - login-*: de volledige login in Chromium, Firefox en WebKit, inclusief het SameSite=Strict-sessiecookie na de tussenpagina.
// - tenants: de cross-tenant-scenario's (cookie, modules, uitloggen, onbekende host); server-gedrag, dus één browser volstaat.
export default defineConfig({
  testDir: "./tests",
  outputDir: "./rapport/test-resultaten",
  // De scenario's loggen in als dezelfde gebruiker en delen Keycloak-sessies: achter elkaar, zodat ze elkaar niet storen.
  workers: 1,
  fullyParallel: false,
  retries: process.env.CI ? 1 : 0,
  timeout: 60_000,
  expect: { timeout: 15_000 },
  forbidOnly: !!process.env.CI,
  reporter: [
    ["list"],
    ["html", { open: "never", outputFolder: "./rapport/html" }],
    ["./support/rapport-reporter.ts"],
  ],
  globalSetup: "./support/global-setup.ts",
  use: {
    locale: "nl-NL",
    trace: "retain-on-failure",
    // De stack praat http op *.localhost; het adres hoeft niet te verschillen van de hostnaam.
    extraHTTPHeaders: {},
  },
  metadata: { stack: FRONTEND_ADRES },
  projects: [
    {
      name: "login-chromium",
      testMatch: "login.spec.ts",
      use: { ...devices["Desktop Chrome"] },
    },
    {
      name: "login-firefox",
      testMatch: "login.spec.ts",
      use: { ...devices["Desktop Firefox"] },
    },
    {
      name: "login-webkit",
      testMatch: "login.spec.ts",
      use: { ...devices["Desktop Safari"] },
    },
    {
      name: "tenants",
      testIgnore: "login.spec.ts",
      use: { ...devices["Desktop Chrome"] },
    },
  ],
});
