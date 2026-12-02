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
import { KEYCLOAK, GEBRUIKER, WACHTWOORD, adminWachtwoord } from "./omgeving";

// Beheer van de demo-realms via de admin-API van Keycloak: het demo-wachtwoord zetten (het realm bewaart alleen een hash) en
// de Keycloak-sessies van de gebruiker lezen of beëindigen. Alleen voor de voorbereiding en de controle; de logins zelf lopen
// door de browser.
async function adminHeaders(): Promise<Record<string, string>> {
  const antwoord = await fetch(
    `${KEYCLOAK}/realms/master/protocol/openid-connect/token`,
    {
      method: "POST",
      body: new URLSearchParams({
        grant_type: "password",
        client_id: "admin-cli",
        username: "admin",
        password: adminWachtwoord(),
      }),
    },
  );
  if (!antwoord.ok)
    throw new Error(`Admin-token ophalen mislukt (${antwoord.status})`);
  const { access_token } = (await antwoord.json()) as { access_token: string };
  return {
    authorization: `Bearer ${access_token}`,
    "content-type": "application/json",
  };
}

async function gebruikerId(
  realm: string,
  headers: Record<string, string>,
): Promise<string> {
  const antwoord = await fetch(
    `${KEYCLOAK}/admin/realms/${realm}/users?username=${GEBRUIKER}&exact=true`,
    { headers },
  );
  const [gebruiker] = (await antwoord.json()) as { id: string }[];
  if (!gebruiker)
    throw new Error(
      `Gebruiker ${GEBRUIKER} ontbreekt in realm ${realm}: heeft keycloak-config het realm geladen?`,
    );
  return gebruiker.id;
}

export async function zetDemoWachtwoord(realm: string): Promise<void> {
  const headers = await adminHeaders();
  const id = await gebruikerId(realm, headers);
  const antwoord = await fetch(
    `${KEYCLOAK}/admin/realms/${realm}/users/${id}/reset-password`,
    {
      method: "PUT",
      headers,
      body: JSON.stringify({
        type: "password",
        value: WACHTWOORD,
        temporary: false,
      }),
    },
  );
  if (antwoord.status !== 204)
    throw new Error(
      `Wachtwoord zetten in realm ${realm} mislukt (${antwoord.status})`,
    );
}

/** De ID's van de Keycloak-sessies van de demo-gebruiker in het realm. Vergelijk ze voor en na een handeling: eerdere logins laten sessies achter. */
export async function keycloakSessieIds(realm: string): Promise<string[]> {
  const headers = await adminHeaders();
  const id = await gebruikerId(realm, headers);
  const antwoord = await fetch(
    `${KEYCLOAK}/admin/realms/${realm}/users/${id}/sessions`,
    { headers },
  );
  return ((await antwoord.json()) as { id: string }[]).map((s) => s.id);
}

/** Beëindigt alle Keycloak-sessies van de gebruiker, zoals een beheerder of een ander inlogpunt dat doet; Keycloak stuurt dan back-channel logout. */
export async function beeindigKeycloakSessies(realm: string): Promise<void> {
  const headers = await adminHeaders();
  const id = await gebruikerId(realm, headers);
  const antwoord = await fetch(
    `${KEYCLOAK}/admin/realms/${realm}/users/${id}/logout`,
    { method: "POST", headers },
  );
  if (antwoord.status !== 204)
    throw new Error(
      `Sessies beëindigen in realm ${realm} mislukt (${antwoord.status})`,
    );
}
