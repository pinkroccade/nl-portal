// De Keycloak-workflow die het BSN uit de database opruimt (#797): een burger die inlogt via een koppeling krijgt een Keycloak-gebruiker
// met de NameID (het BSN) in `federated_identity`; de workflow verwijdert die gebruiker na de bewaartermijn. keycloak-config-cli
// (6.5.1-26.5.5) kent geen workflows (die API is nieuw in Keycloak 26.8): het realm-JSON bevat ze dus niet, ze gaan er na de import
// via de admin-API in (`pasWorkflowToe`, mise run keycloak:workflows).
// Zonder externe dependencies, zoals de andere scripts in deze map.

import { duurInSeconden } from "./realm.mjs";

export const WORKFLOW_NAAM = "bsn-opruimen";
/** Standaard bewaartermijn van een gebruiker na de laatste login; per tenant te overschrijven met `accountBewaartermijn`. */
export const STANDAARD_BEWAARTERMIJN = "PT24H";
const MAX_ABSOLUUT = "PT8H";

/**
 * De workflow als YAML. De termijn moet minstens de absolute sessieduur zijn, anders verdwijnt de gebruiker midden in een sessie.
 * @param {object} p
 * @param {object} p.tenant het tenantbestand (`accountBewaartermijn?`, `sessie.absoluut?`)
 */
export function genereerWorkflow({ tenant }) {
  const termijn = tenant.accountBewaartermijn ?? STANDAARD_BEWAARTERMIJN;
  const seconden = duurInSeconden(String(termijn));
  const absoluut = duurInSeconden(tenant.sessie?.absoluut ?? MAX_ABSOLUUT);
  if (seconden < absoluut) throw new Error(`accountBewaartermijn ${termijn} is korter dan de absolute sessieduur (${tenant.sessie?.absoluut ?? MAX_ABSOLUUT})`);
  return `name: ${WORKFLOW_NAAM}\non: user-authenticated\nsteps:\n  - uses: delete-user\n    after: ${termijn}\n`;
}

/**
 * Zet de workflow in een realm via de admin-API; een bestaande workflow met dezelfde naam wordt eerst verwijderd (herhaalbaar).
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
  const bestaand = await (await aanroep("", { headers: { accept: "application/json" } })).json();
  for (const w of bestaand.filter((w) => w.name === WORKFLOW_NAAM)) await aanroep(`/${w.id}`, { method: "DELETE" });
  await aanroep("", { method: "POST", headers: { "content-type": "application/yaml" }, body: yaml });
}
