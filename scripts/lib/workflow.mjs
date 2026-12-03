// De Keycloak-workflow die het BSN uit de database opruimt (#797): een burger die inlogt via een koppeling krijgt een Keycloak-gebruiker
// met de NameID (het BSN) in `federated_identity`; de workflow verwijdert die gebruiker na de bewaartermijn. De termijn telt vanaf de
// eerste login binnen een termijn: zonder `concurrency` schuift een tweede login de verwijdering niet op. keycloak-config-cli
// (6.5.1-26.5.5) kent naar verwachting geen workflows (die API is nieuw in Keycloak 26.8; afgeleid uit de versie, niet geprobeerd): het
// realm-JSON bevat ze dus niet, ze gaan er na de import via de admin-API in (`pasWorkflowToe`, mise run keycloak:workflows).
// Zonder externe dependencies, zoals de andere scripts in deze map.

import { duurInSeconden } from "./realm.mjs";

export const WORKFLOW_NAAM = "bsn-opruimen";
/** Standaard bewaartermijn van een gebruiker na de eerste login binnen een termijn. */
export const STANDAARD_BEWAARTERMIJN = "PT24H";
const MAX_ABSOLUUT = "PT8H";

/**
 * De bewaartermijn voor een realm uit de omgeving: `KEYCLOAK_BEWAARTERMIJN_<REALM>` (realmnaam in hoofdletters, andere tekens als `_`),
 * anders `KEYCLOAK_BEWAARTERMIJN`, anders de standaard. De termijn staat bewust niet in het tenantbestand (het schema kent hem niet).
 */
export function termijnVoor(realm, env = process.env) {
  const sleutel = `KEYCLOAK_BEWAARTERMIJN_${realm.toUpperCase().replace(/[^A-Z0-9]/g, "_")}`;
  return env[sleutel] || env.KEYCLOAK_BEWAARTERMIJN || STANDAARD_BEWAARTERMIJN;
}

/**
 * De workflow als YAML. De termijn moet minstens de absolute sessieduur zijn.
 * @param {object} p
 * @param {string} [p.termijn] ISO-8601-duur, standaard PT24H
 * @param {object} [p.tenant] het tenantbestand (`sessie.absoluut?`)
 */
export function genereerWorkflow({ termijn = STANDAARD_BEWAARTERMIJN, tenant = {} } = {}) {
  const seconden = duurInSeconden(String(termijn));
  const absoluut = duurInSeconden(tenant.sessie?.absoluut ?? MAX_ABSOLUUT);
  if (seconden < absoluut) throw new Error(`bewaartermijn ${termijn} is korter dan de absolute sessieduur (${tenant.sessie?.absoluut ?? MAX_ABSOLUUT})`);
  return `name: ${WORKFLOW_NAAM}\non: user-authenticated\nsteps:\n  - uses: delete-user\n    after: ${termijn}\n`;
}

// De definitie van onze eigen, vaste YAML-vorm als vergelijkbaar object (zonder id's, die Keycloak zelf toekent).
function definitieUitYaml(yaml) {
  const trigger = /^on: (.+)$/m.exec(yaml)?.[1].trim();
  const stappen = [...yaml.matchAll(/^\s*- uses: (.+)\n(?:\s+after: (.+)\n?)?/gm)].map((m) => ({ uses: m[1].trim(), after: m[2]?.trim() }));
  return { on: trigger, steps: stappen };
}
const definitieUitKeycloak = (w) => ({ on: w.on, steps: (w.steps ?? []).map((s) => ({ uses: s.uses, after: s.after })) });

/**
 * Zet de workflow in een realm via de admin-API, idempotent en zonder te verwijderen: een verwijderde workflow neemt alle ingeplande
 * verwijderingen mee en een nieuwe bindt zich niet aan bestaande gebruikers. Ontbreekt hij: POST; gelijk: niets; anders: PUT.
 * @param {object} p
 * @param {string} p.keycloakUrl basis-URL van Keycloak, zonder slash
 * @param {string} p.realm
 * @param {string} p.yaml uit `genereerWorkflow`
 * @param {string} p.token admin-token (bearer)
 */
export async function pasWorkflowToe({ keycloakUrl, realm, yaml, token, fetchFn = fetch }) {
  const basis = `${keycloakUrl}/admin/realms/${encodeURIComponent(realm)}/workflows`;
  const aanroep = async (pad, init = {}) => {
    const r = await fetchFn(`${basis}${pad}`, { ...init, headers: { authorization: `Bearer ${token}`, ...(init.headers ?? {}) } });
    if (!r.ok) throw new Error(`${init.method ?? "GET"} workflows${pad} in realm ${realm}: ${r.status} ${await r.text()}`);
    return r;
  };
  const bestaand = (await (await aanroep("", { headers: { accept: "application/json" } })).json()).find((w) => w.name === WORKFLOW_NAAM);
  const headers = { "content-type": "application/yaml" };
  if (!bestaand) return aanroep("", { method: "POST", headers, body: yaml });
  if (JSON.stringify(definitieUitKeycloak(bestaand)) === JSON.stringify(definitieUitYaml(yaml))) return;
  return aanroep(`/${bestaand.id}`, { method: "PUT", headers, body: yaml });
}
