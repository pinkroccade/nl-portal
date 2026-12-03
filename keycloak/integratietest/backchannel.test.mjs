// Integratietest van back-channel logout (#551, review van epic #499): wat stuurt een echte Keycloak naar de back-channel-URL van
// `nl-portal-backend`? De backend (BackchannelLogout.kt) controleert typ, alg, kid, iss, aud, events, sid, jti en de afwezigheid van nonce;
// hier leggen we vast dat het token van de echte Keycloak daaraan voldoet, zodat een Keycloak-update die het formaat wijzigt faalt.
// De URL van de client wijst tijdelijk naar een luisteraar op de host (`host.docker.internal`); de oorspronkelijke waarde wordt hersteld.
import { after, before, describe, it } from "node:test";
import assert from "node:assert/strict";
import http from "node:http";
import { createPublicKey, createVerify } from "node:crypto";
import { KC, admin, decodeJwt, deletePortalUsers, login, exchange, portalUsers, provisionDigidSigningCert, waitForKeycloak } from "./stack.mjs";

const ontvangen = [];
let server;
let poort;
let clientUuid;
let oorspronkelijk;

before(async () => {
  await waitForKeycloak();
  await provisionDigidSigningCert();
  server = http.createServer((req, res) => {
    let body = "";
    req.on("data", (d) => (body += d));
    req.on("end", () => {
      ontvangen.push({ method: req.method, url: req.url, contentType: req.headers["content-type"], body });
      res.writeHead(200).end();
    });
  });
  await new Promise((r) => server.listen(0, "0.0.0.0", r));
  poort = server.address().port;
  const clients = await (await admin("/portal/clients?clientId=nl-portal-backend")).json();
  clientUuid = clients[0].id;
  oorspronkelijk = clients[0];
  const aangepast = structuredClone(oorspronkelijk);
  aangepast.attributes["backchannel.logout.url"] = `http://host.docker.internal:${poort}/api/public/backchannel-logout`;
  aangepast.attributes["backchannel.logout.session.required"] = "true";
  await admin(`/portal/clients/${clientUuid}`, { method: "PUT", body: JSON.stringify(aangepast) });
});

after(async () => {
  if (oorspronkelijk) await admin(`/portal/clients/${clientUuid}`, { method: "PUT", body: JSON.stringify(oorspronkelijk) });
  await deletePortalUsers();
  await new Promise((r) => server?.close(r));
});

describe("back-channel logout van de echte Keycloak", () => {
  it("stuurt een ondertekend logout-token met de claims die de backend verwacht", async () => {
    const result = await login({ idp: "digid", username: "jan", password: "jan" });
    assert.ok(result.code, `geen code: ${result.pageText}`);
    const tokens = await exchange(result);
    const idToken = decodeJwt(tokens.id_token);

    const [gebruiker] = await portalUsers();
    await admin(`/portal/users/${gebruiker.id}/logout`, { method: "POST" });
    for (let i = 0; i < 50 && ontvangen.length === 0; i++) await new Promise((r) => setTimeout(r, 200));

    assert.equal(ontvangen.length, 1, "Keycloak roept de back-channel-URL precies een keer aan");
    const verzoek = ontvangen[0];
    assert.equal(verzoek.method, "POST");
    assert.match(verzoek.contentType, /application\/x-www-form-urlencoded/);
    const jwt = new URLSearchParams(verzoek.body).get("logout_token");
    assert.ok(jwt, "de body bevat logout_token");

    const [kopRuw, , handtekening] = jwt.split(".");
    const kop = JSON.parse(Buffer.from(kopRuw, "base64url").toString());
    const claims = decodeJwt(jwt);

    assert.equal(kop.alg, "RS256");
    assert.ok(kop.kid, "kid staat in de kop");
    assert.ok(["logout+jwt", "JWT"].includes(kop.typ), `typ: ${kop.typ}`);
    assert.equal(claims.iss, `${KC}/realms/portal`);
    assert.ok([].concat(claims.aud).includes("nl-portal-backend"));
    assert.ok("http://schemas.openid.net/event/backchannel-logout" in claims.events);
    assert.ok(claims.jti, "jti");
    assert.equal(claims.nonce, undefined, "geen nonce (OIDC back-channel logout 2.4)");
    assert.equal(claims.sid, idToken.sid, "sid is die van de sessie van het ID-token");
    assert.ok(claims.iat);

    const jwks = await (await fetch(`${KC}/realms/portal/protocol/openid-connect/certs`)).json();
    const sleutel = jwks.keys.find((k) => k.kid === kop.kid);
    assert.ok(sleutel, "de kid staat in de JWKS van de realm");
    const geldig = createVerify("RSA-SHA256")
      .update(jwt.split(".").slice(0, 2).join("."))
      .verify(createPublicKey({ key: sleutel, format: "jwk" }), Buffer.from(handtekening, "base64url"));
    assert.ok(geldig, "de handtekening klopt met de JWKS van de realm");
  });
});
