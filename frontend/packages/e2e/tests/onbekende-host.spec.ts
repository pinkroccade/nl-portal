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
import { BOSRAND, FRONTEND_POORT, TENANTS } from "../support/omgeving";
import { verzoek } from "../support/inloggen";
import { neemWaar, verwacht } from "../support/rapport";

// Een host die bij geen enkele tenant hoort, krijgt van de backend een kale 404: geen standaardtenant en geen tenantinformatie (ADR 0021).
// De statische SPA-bestanden van de nginx zijn voor elke host gelijk en bevatten geen tenantgegevens; wat telt zijn de paden die naar de backend lopen.
const BACKEND_PADEN: { methode: "GET" | "POST"; pad: string }[] = [
  { methode: "GET", pad: "/api/public/sessie" },
  { methode: "GET", pad: "/api/public/frontend" },
  {
    methode: "GET",
    pad: `/oauth2/authorization/${BOSRAND.oin}?inlogmiddel=gebruikersnaam`,
  },
  { methode: "POST", pad: "/graphql" },
];

const ONBEKENDE_HOSTS = [
  `onbekend.localhost:${FRONTEND_POORT}`,
  `debosrand.localhost.evil.example:${FRONTEND_POORT}`,
  `127.0.0.1:${FRONTEND_POORT}`,
];

for (const host of ONBEKENDE_HOSTS) {
  test(`onbekende host: ${host} krijgt een kale 404 zonder tenantinformatie`, async ({
    playwright,
  }, info) => {
    verwacht(
      info,
      `Elk backendpad (sessie, frontendconfiguratie, inlogstart, GraphQL) geeft 404 met een leeg antwoord, zonder cookies en zonder tenantnamen of OIN's in headers of body`,
    );
    const waargenomen: string[] = [];
    for (const { methode, pad } of BACKEND_PADEN) {
      const antwoord = await verzoek(playwright, host, pad, {
        methode,
        headers: { "content-type": "application/json" },
        data: methode === "POST" ? { query: "{ __typename }" } : undefined,
      });
      waargenomen.push(`${methode} ${pad.split("?")[0]} = ${antwoord.status}`);
      expect(antwoord.status, `${methode} ${pad}`).toBe(404);
      expect(antwoord.tekst, `${pad}: leeg lichaam`).toBe("");
      expect(
        antwoord.headers["set-cookie"],
        `${pad}: geen cookies`,
      ).toBeUndefined();
      const zichtbaar =
        JSON.stringify(antwoord.headers).toLowerCase() +
        antwoord.tekst.toLowerCase();
      for (const tenant of TENANTS) {
        expect(zichtbaar, `${pad}: geen OIN van ${tenant.naam}`).not.toContain(
          tenant.oin,
        );
        expect(zichtbaar, `${pad}: geen naam van ${tenant.naam}`).not.toContain(
          tenant.naam.toLowerCase(),
        );
        expect(
          zichtbaar,
          `${pad}: geen domein van ${tenant.naam}`,
        ).not.toContain(tenant.host.split(":")[0]);
      }
    }
    neemWaar(info, waargenomen.join("; "));
  });
}

test("onbekende host: een meegestuurde X-Forwarded-Host of Forwarded van een echte tenant verandert dat niet", async ({
  playwright,
}, info) => {
  verwacht(
    info,
    `Een client die zich via X-Forwarded-Host of Forwarded als ${BOSRAND.naam} voordoet, krijgt toch 404: de nginx overschrijft die headers met de echte host`,
  );
  const onbekend = `onbekend.localhost:${FRONTEND_POORT}`;
  const varianten: Record<string, string>[] = [
    { "x-forwarded-host": BOSRAND.host },
    { forwarded: `host=${BOSRAND.host}` },
  ];
  for (const headers of varianten) {
    const antwoord = await verzoek(playwright, onbekend, "/api/public/sessie", {
      headers,
    });
    expect(antwoord.status, JSON.stringify(headers)).toBe(404);
    expect(antwoord.tekst).toBe("");
  }
  neemWaar(
    info,
    "X-Forwarded-Host en Forwarded van De Bosrand bij een onbekende Host: 404",
  );
});
