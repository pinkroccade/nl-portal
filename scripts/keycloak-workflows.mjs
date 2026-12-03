#!/usr/bin/env node
// Zet de BSN-opruimworkflow (#797, scripts/lib/workflow.mjs) in het realm van elke tenant van een draaiende Keycloak. Draai dit na de
// realm-import (keycloak-config-cli kent naar verwachting geen workflows) en na elke wijziging van de bewaartermijn; herhalen laat de
// ingeplande verwijderingen intact (bestaat de workflow en is de definitie gelijk, dan gebeurt er niets; anders PUT).
// De bewaartermijn (ISO-8601, standaard PT24H) komt uit KEYCLOAK_BEWAARTERMIJN of per realm uit KEYCLOAK_BEWAARTERMIJN_<REALM>
// (hoofdletters, andere tekens als `_`, bijvoorbeeld KEYCLOAK_BEWAARTERMIJN_NLPORTAL); hij staat niet in het tenantbestand.
// Gebruik: mise run keycloak:workflows (lokaal: Keycloak op KEYCLOAK_URL, standaard http://localhost:8082, beheerder `admin`;
// het wachtwoord komt uit KEYCLOAK_ADMIN_PASSWORD of docker-compose/.env).
// Usage: node scripts/keycloak-workflows.mjs [--root <repo-root>]

import { existsSync, readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { COMPOSE_ENV, TENANTS_MAP, leesEnv, realmNaam } from "./dev-setup.mjs";
import { leesTenantbestanden } from "./lib/tenantbestand.mjs";
import { genereerWorkflow, pasWorkflowToe, termijnVoor } from "./lib/workflow.mjs";

export async function zetWorkflows({ root, keycloakUrl, wachtwoord, env = process.env, fetchFn = fetch }) {
  const r = await fetchFn(`${keycloakUrl}/realms/master/protocol/openid-connect/token`, {
    method: "POST",
    body: new URLSearchParams({ grant_type: "password", client_id: "admin-cli", username: "admin", password: wachtwoord }),
  });
  if (!r.ok) throw new Error(`Inloggen als beheerder bij Keycloak mislukt: ${r.status}`);
  const token = (await r.json()).access_token;
  const gedaan = [];
  for (const tenant of leesTenantbestanden(join(root, TENANTS_MAP))) {
    const realm = realmNaam(tenant.oin);
    await pasWorkflowToe({ keycloakUrl, realm, yaml: genereerWorkflow({ tenant, termijn: termijnVoor(realm, env) }), token, fetchFn });
    gedaan.push(realm);
  }
  return gedaan;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const i = process.argv.indexOf("--root");
  const root = i >= 0 ? resolve(process.argv[i + 1]) : resolve(dirname(fileURLToPath(import.meta.url)), "..");
  const envPad = join(root, COMPOSE_ENV);
  const bestand = existsSync(envPad) ? leesEnv(readFileSync(envPad, "utf8")) : {};
  const wachtwoord = process.env.KEYCLOAK_ADMIN_PASSWORD ?? bestand.KEYCLOAK_ADMIN_PASSWORD;
  if (!wachtwoord) throw new Error("KEYCLOAK_ADMIN_PASSWORD ontbreekt: draai eerst mise run dev:setup");
  const keycloakUrl = process.env.KEYCLOAK_URL ?? `http://localhost:${bestand.KEYCLOAK_PORT ?? 8082}`;
  const gedaan = await zetWorkflows({ root, keycloakUrl, wachtwoord });
  console.log(`Workflow bsn-opruimen gezet in: ${gedaan.join(", ")}`);
}
