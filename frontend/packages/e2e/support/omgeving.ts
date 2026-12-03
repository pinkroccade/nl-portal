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
import { readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

// De omgeving van de quickstart-stack (docker-compose/compose.yaml) zoals `mise run smoke:stack` hem opzet. Alles is te
// overschrijven voor een stack op andere poorten; de standaardwaarden zijn die van de quickstart.
const repoRoot = resolve(
  dirname(fileURLToPath(import.meta.url)),
  "..",
  "..",
  "..",
  "..",
);

export const FRONTEND_POORT = process.env.E2E_FRONTEND_POORT ?? "3000";
/** Waar de verbinding naartoe gaat: de frontend-nginx. De tenant volgt uit de `Host`-header, niet uit dit adres. */
export const FRONTEND_ADRES = `127.0.0.1:${FRONTEND_POORT}`;
/** De publieke URL van Keycloak; de issuer van elke tenant begint hiermee. */
export const KEYCLOAK = process.env.E2E_KEYCLOAK_URL ?? "http://localhost:8082";

export const WACHTWOORD = "Demo-Wachtwoord-1!";
export const GEBRUIKER = "burger";

export type Tenant = {
  /** Korte sleutel voor testnamen en het rapport. */
  sleutel: "bosrand" | "wijdeveld";
  naam: string;
  oin: string;
  host: string;
  /** `http://<host>`: de origin van de tenant in de browser. */
  origin: string;
  /** De Keycloak-realm van de tenant: De Bosrand heet `nlportal`, elke andere tenant heeft zijn OIN als realmnaam (ADR 0021). */
  realm: string;
};

const tenant = (
  sleutel: Tenant["sleutel"],
  naam: string,
  oin: string,
  domein: string,
  realm: string,
): Tenant => {
  const host = `${domein}:${FRONTEND_POORT}`;
  return { sleutel, naam, oin, host, origin: `http://${host}`, realm };
};

export const BOSRAND = tenant(
  "bosrand",
  "Gemeente De Bosrand",
  "00000099000000000001",
  "debosrand.localhost",
  "nlportal",
);
export const WIJDEVELD = tenant(
  "wijdeveld",
  "Gemeente Het Wijde Veld",
  "00000099000000000002",
  "hetwijdeveld.localhost",
  "00000099000000000002",
);
export const TENANTS = [BOSRAND, WIJDEVELD];

/** Het sessiecookie van de BFF: `__Host-` (host-only, Secure, path=/), HttpOnly en SameSite=Strict. */
export const SESSIE_COOKIE = "__Host-Http-NLP";

export function adminWachtwoord(): string {
  if (process.env.KEYCLOAK_ADMIN_PASSWORD)
    return process.env.KEYCLOAK_ADMIN_PASSWORD;
  const dotenv = readFileSync(join(repoRoot, "docker-compose", ".env"), "utf8");
  const regel = /^KEYCLOAK_ADMIN_PASSWORD=(.*)$/m.exec(dotenv);
  if (!regel)
    throw new Error(
      "KEYCLOAK_ADMIN_PASSWORD ontbreekt: draai eerst `mise run dev:setup`",
    );
  return regel[1].trim();
}
