// Integratietest van de BSN-opruimworkflow (#797): na een login via een koppeling staat de NameID (hier het nep-BSN 999990008) in
// `federated_identity` en `user_entity`; de workflow `bsn-opruimen` (scripts/lib/workflow.mjs) verwijdert de gebruiker na de
// bewaartermijn en daarmee de koppeling. De test gebruikt een termijn van 12 seconden en een stap-interval van 3 seconden (compose.yaml).
// De IdP is, zoals in handmatig.test.mjs, een kleine HTTP-server die een ondertekende SAML-response met het BSN als NameID stuurt.
import { after, before, describe, it } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { createServer } from "node:http";
import { KC, admin, deletePortalUsers, exchange, login, portalUsers, waitForKeycloak } from "./stack.mjs";
import { assertion, nieuweSleutel, nieuwId, response } from "./saml-idp.mjs";
import { genereerWorkflow, pasWorkflowToe } from "../../scripts/lib/workflow.mjs";

const BSN = "999990008";
const SP = `${KC}/realms/portal`;
const ENDPOINT = `${SP}/broker/digid-handmatig/endpoint`;
const IDP_POORT = 18082;
const IDP = `http://localhost:${IDP_POORT}/idp`;
const MIDDEN = "urn:oasis:names:tc:SAML:2.0:ac:classes:MobileTwoFactorContract";
const DOCKER = process.env.DOCKER_BIN ?? "docker";

const psql = (sql) => {
  const r = spawnSync(DOCKER, ["exec", "nlp-keycloak-it-database-1", "psql", "-U", "keycloak", "-d", "keycloak", "-At", "-c", sql], { encoding: "utf8" });
  assert.equal(r.status, 0, r.stderr);
  return r.stdout.trim();
};
const yamlMet = (termijn) => genereerWorkflow({ termijn, tenant: { sessie: { absoluut: "PT10S" } } });
const adminToken = async () => {
  const r = await fetch(`${KC}/realms/master/protocol/openid-connect/token`, {
    method: "POST",
    body: new URLSearchParams({ grant_type: "password", client_id: "admin-cli", username: "admin", password: "admin" }),
  });
  return (await r.json()).access_token;
};
const workflows = async () => (await admin("/portal/workflows", { headers: { accept: "application/json" } })).json();
const koppelingen = () => Number(psql(`select count(*) from federated_identity where federated_user_id = '${BSN}'`));
const wachtOp = async (voorwaarde, ms) => {
  const start = Date.now();
  while (!voorwaarde()) {
    if (Date.now() - start > ms) return false;
    await new Promise((r) => setTimeout(r, 1000));
  }
  return true;
};

let server;
let sleutel;
before(async () => {
  await waitForKeycloak();
  sleutel = nieuweSleutel("idp-bsn-opruimen");
  server = createServer((req, res) => {
    let body = "";
    req.on("data", (c) => (body += c));
    req.on("end", () => {
      const form = new URLSearchParams(body);
      const requestId = /ID="([^"]+)"/.exec(Buffer.from(form.get("SAMLRequest") ?? "", "base64").toString("utf8"))?.[1];
      const xml = response({
        requestId, endpoint: ENDPOINT, idp: IDP,
        assertions: assertion({ id: nieuwId(), requestId, endpoint: ENDPOINT, sp: SP, idp: IDP, subject: BSN, authn: [MIDDEN], attributen: [{ naam: "urn:nl-eid-gdi:1.0:ActingSubjectID", waarden: [BSN] }], sleutel }),
      });
      const relay = (form.get("RelayState") ?? "").replace(/&/g, "&amp;").replace(/"/g, "&quot;");
      res.setHeader("content-type", "text/html");
      res.end(`<html><body><form method="post" action="${ENDPOINT}"><input type="hidden" name="SAMLResponse" value="${Buffer.from(xml).toString("base64")}"/><input type="hidden" name="RelayState" value="${relay}"/></form></body></html>`);
    });
  });
  await new Promise((resolve) => server.listen(IDP_POORT, resolve));
  const idp = await (await admin("/portal/identity-provider/instances/digid-handmatig")).json();
  Object.assign(idp.config, { validateSignature: "true", wantAssertionsSigned: "true", signingCertificate: sleutel.certificaat });
  await admin("/portal/identity-provider/instances/digid-handmatig", { method: "PUT", body: JSON.stringify(idp) });
  await deletePortalUsers();
});
after(() => server?.close());

const pas = async (termijn) =>
  pasWorkflowToe({ keycloakUrl: KC, realm: "portal", yaml: yamlMet(termijn), token: await adminToken() });
const inloggen = async () => exchange(await login({ idp: "digid-handmatig", username: "x", password: "x" }));

describe("BSN-opruimworkflow (#797)", () => {
  it("verwijdert de gebruiker en de federated_identity na de bewaartermijn", async () => {
    await pas("PT12S");

    await inloggen();
    assert.equal(koppelingen(), 1, "na de login staat het BSN in federated_identity");
    assert.ok((await portalUsers()).length >= 1, "na de login bestaat de gebruiker");

    assert.ok(await wachtOp(() => koppelingen() === 0, 90_000), "de federated_identity is niet binnen 90 seconden verwijderd");
    assert.equal((await portalUsers()).length, 0, "de gebruiker is verwijderd");
    assert.equal(psql(`select count(*) from user_entity where username like 'digid-handmatig.%'`), "0");
  });

  it("laat een ingeplande verwijdering intact als de workflow opnieuw wordt toegepast met dezelfde definitie", async () => {
    await pas("PT12S");
    const [voor] = await workflows();
    await inloggen();
    assert.equal(koppelingen(), 1);

    await pas("PT12S");
    await pas("PT12S");
    const na = await workflows();
    assert.equal(na.length, 1);
    assert.equal(na[0].id, voor.id, "de workflow is niet verwijderd en opnieuw aangemaakt");

    assert.ok(await wachtOp(() => koppelingen() === 0, 90_000), "de verwijdering ging verloren door het opnieuw toepassen");
    assert.equal((await portalUsers()).length, 0);
  });

  it("past een gewijzigde termijn toe met een update (PUT) en behoudt de ingeplande verwijdering", async () => {
    await pas("PT12S");
    const [voor] = await workflows();
    await inloggen();
    assert.equal(koppelingen(), 1);

    await pas("PT20S");
    const na = await workflows();
    assert.equal(na.length, 1);
    assert.equal(na[0].id, voor.id, "de workflow is bijgewerkt, niet vervangen");
    assert.equal(na[0].steps[0].after, "PT20S", "de nieuwe termijn is toegepast");

    assert.ok(await wachtOp(() => koppelingen() === 0, 90_000), "de ingeplande verwijdering is bij de update verloren gegaan");
  });
});
