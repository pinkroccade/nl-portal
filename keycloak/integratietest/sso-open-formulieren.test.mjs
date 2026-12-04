// Integratietest van SSO en single logout tussen NL Portal en Open Formulieren (#495, epic #485): twee clients in dezelfde realm.
// Wat DigiD Eenmalig inloggen vraagt, bewijzen we tegen een echte Keycloak: wie in het portaal is ingelogd, is stil ingelogd in
// Open Formulieren (`prompt=none` geeft een code zonder scherm), en uitloggen in de één beëindigt de realm-sessie en dus ook de ander,
// waarbij Keycloak beide back-channel-URL's aanroept. De client `open-formulieren` staat in `realms/portal-realm.json`; de
// back-channel-URL's wijzen tijdelijk naar een luisteraar op de host en worden daarna hersteld, zoals in backchannel.test.mjs.
import { after, afterEach, before, describe, it } from "node:test";
import assert from "node:assert/strict";
import http from "node:http";
import { KC, Jar, admin, decodeJwt, deletePortalUsers, exchange, login, provisionDigidSigningCert, waitForKeycloak } from "./stack.mjs";

const OF_REDIRECT = "http://localhost:18083/auth/oidc/callback";
const OF_SECRET = "open-formulieren-secret";
const CLIENTS = ["nl-portal-backend", "open-formulieren"];
const ontvangen = [];
let server;
const oorspronkelijk = new Map();

before(async () => {
  await waitForKeycloak();
  await provisionDigidSigningCert();
  server = http.createServer((req, res) => {
    let body = "";
    req.on("data", (d) => (body += d));
    req.on("end", () => {
      ontvangen.push(decodeJwt(new URLSearchParams(body).get("logout_token")));
      res.writeHead(200).end();
    });
  });
  await new Promise((r) => server.listen(0, "0.0.0.0", r));
  const poort = server.address().port;
  for (const clientId of CLIENTS) {
    const [client] = await (await admin(`/portal/clients?clientId=${clientId}`)).json();
    oorspronkelijk.set(client.id, structuredClone(client));
    client.attributes["backchannel.logout.url"] = `http://host.docker.internal:${poort}/backchannel-logout`;
    client.attributes["backchannel.logout.session.required"] = "true";
    await admin(`/portal/clients/${client.id}`, { method: "PUT", body: JSON.stringify(client) });
  }
});

afterEach(async () => {
  ontvangen.length = 0;
  await deletePortalUsers();
});

after(async () => {
  for (const [id, client] of oorspronkelijk) await admin(`/portal/clients/${id}`, { method: "PUT", body: JSON.stringify(client) });
  await new Promise((r) => server?.close(r));
});

async function openFormulierenToken(result) {
  const r = await fetch(`${KC}/realms/portal/protocol/openid-connect/token`, {
    method: "POST",
    body: new URLSearchParams({ grant_type: "authorization_code", code: result.code, redirect_uri: OF_REDIRECT, client_id: "open-formulieren", client_secret: OF_SECRET, code_verifier: result.verifier }),
  });
  const body = await r.json();
  assert.ok(r.ok, `tokenuitwisseling van open-formulieren mislukt: ${JSON.stringify(body)}`);
  return body;
}

const stilInOpenFormulieren = (jar) => login({ prompt: "none", jar, clientId: "open-formulieren", redirectUri: OF_REDIRECT });
/** Zonder sessie weigert Keycloak de stille login: een foutredirect (login_required) of, in dit realm zonder wachtwoordformulier, een foutpagina; in beide gevallen geen code. */
function geenSessie(result) {
  assert.equal(result.code, null, "er hoort geen sessie meer te zijn, maar Keycloak gaf een code");
  assert.ok(result.error === "login_required" || result.pageText, `geen foutantwoord: ${JSON.stringify(result.trace)}`);
}

const stilInPortaal = (jar) => login({ prompt: "none", jar });

/** Logt in het portaal in (DigiD, gesimuleerd) en daarna stil in Open Formulieren met dezelfde browsersessie. */
async function inloggenInBeide() {
  const jar = new Jar();
  const portaal = await login({ idp: "digid", username: "jan", password: "jan", jar });
  assert.ok(portaal.code, `geen code in het portaal: ${portaal.pageText ?? portaal.error}`);
  const portaalTokens = await exchange(portaal);
  const of = await stilInOpenFormulieren(jar);
  assert.ok(of.code, `Open Formulieren kreeg geen stille login: ${of.error} ${of.errorDescription}`);
  return { jar, portaalTokens, ofTokens: await openFormulierenToken(of) };
}

async function wachtOpLogouttokens(aantal) {
  for (let i = 0; i < 50 && ontvangen.length < aantal; i++) await new Promise((r) => setTimeout(r, 200));
}

/** RP-initiated logout (OIDC): `id_token_hint` is genoeg voor Keycloak om zonder bevestigingsscherm uit te loggen. */
async function uitloggenVia(idToken, jar, extra = {}) {
  const url = `${KC}/realms/portal/protocol/openid-connect/logout?${new URLSearchParams({ id_token_hint: idToken, ...extra })}`;
  const res = await fetch(url, { redirect: "manual", headers: { cookie: jar.header(url) } });
  jar.store(res);
  assert.ok(res.status < 400, `uitloggen gaf ${res.status}`);
}

describe("SSO en single logout tussen NL Portal en Open Formulieren in dezelfde realm", () => {
  it("zonder portaalsessie geeft prompt=none in Open Formulieren geen sessie (login_required)", async () => {
    const of = await stilInOpenFormulieren(new Jar());
    geenSessie(of);
  });

  it("ingelogd in het portaal is stil ingelogd in Open Formulieren: dezelfde realm-sessie en dezelfde gebruiker, zonder tweede scherm", async () => {
    const { portaalTokens, ofTokens } = await inloggenInBeide();
    const portaal = decodeJwt(portaalTokens.id_token);
    const of = decodeJwt(ofTokens.id_token);
    assert.equal(of.sid, portaal.sid, "beide clients delen de realm-sessie");
    assert.equal(of.sub, portaal.sub);
    assert.equal(of.aud, "open-formulieren");
  });

  it("Open Formulieren accepteert geen directe grant en geen autorisatieverzoek zonder PKCE", async () => {
    const r = await fetch(`${KC}/realms/portal/protocol/openid-connect/token`, {
      method: "POST",
      body: new URLSearchParams({ grant_type: "password", client_id: "open-formulieren", client_secret: OF_SECRET, username: "jan", password: "jan" }),
    });
    assert.ok(r.status === 400 || r.status === 401, `directe grant gaf ${r.status}`);
    const params = new URLSearchParams({ client_id: "open-formulieren", redirect_uri: OF_REDIRECT, response_type: "code", scope: "openid", state: "x" });
    const zonderPkce = await fetch(`${KC}/realms/portal/protocol/openid-connect/auth?${params}`, { redirect: "manual" });
    const locatie = zonderPkce.headers.get("location") ?? "";
    assert.ok(zonderPkce.status === 400 || /error=invalid_request/.test(locatie), `een autorisatieverzoek zonder code_challenge werd niet geweigerd (${zonderPkce.status} ${locatie})`);
  });

  it("uitloggen in Open Formulieren beëindigt de realm-sessie: het portaal krijgt een back-channel logout en is niet meer stil ingelogd", async () => {
    const { jar, portaalTokens, ofTokens } = await inloggenInBeide();
    await uitloggenVia(ofTokens.id_token, jar, { post_logout_redirect_uri: "http://localhost:18083/" });
    await wachtOpLogouttokens(2);
    const sid = decodeJwt(portaalTokens.id_token).sid;
    const doelen = ontvangen.filter((t) => t.sid === sid).map((t) => [].concat(t.aud)[0]).sort();
    assert.deepEqual(doelen, ["nl-portal-backend", "open-formulieren"], "Keycloak roept de back-channel-URL van beide clients aan");
    for (const t of ontvangen) assert.ok("http://schemas.openid.net/event/backchannel-logout" in t.events);
    geenSessie(await stilInPortaal(jar));
    geenSessie(await stilInOpenFormulieren(jar));
  });

  it("uitloggen in het portaal beëindigt ook de sessie in Open Formulieren", async () => {
    const { jar, portaalTokens, ofTokens } = await inloggenInBeide();
    await uitloggenVia(portaalTokens.id_token, jar);
    await wachtOpLogouttokens(2);
    const sid = decodeJwt(ofTokens.id_token).sid;
    assert.ok(ontvangen.some((t) => t.sid === sid && [].concat(t.aud).includes("open-formulieren")), "Open Formulieren krijgt een back-channel logout met de sid van zijn sessie");
    geenSessie(await stilInOpenFormulieren(jar));
    geenSessie(await stilInPortaal(jar));
  });
});
