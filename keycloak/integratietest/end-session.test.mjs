// Wat doet Keycloak met `end_session` (OIDC logout) als de BFF hem server-naar-server aanroept met een `id_token_hint` (ADR 0034, #1281)?
// De BFF laat de login alleen doorgaan als de sessie aantoonbaar weg is; deze test legt vast welke antwoorden dat bewijzen:
// 200 voor een geldige, een verlopen en een al beëindigde hint (de sessie bestaat daarna niet meer), 400 voor een hint die niet klopt
// (de sessie blijft bestaan, dus de BFF faalt dicht). Het niveau en BSN van de eerdere login blijven alleen staan als de sessie blijft staan.
import { after, before, describe, it } from "node:test";
import assert from "node:assert/strict";
import { Jar, KC, admin, decodeJwt, exchange, login, waitForKeycloak } from "./stack.mjs";

const LOGOUT_URL = `${KC}/realms/portal/protocol/openid-connect/logout`;

before(waitForKeycloak);
after(() => zetLevensduur(300));

const zetLevensduur = (seconden) => admin("/portal", { method: "PUT", body: JSON.stringify({ realm: "portal", accessTokenLifespan: seconden }) });

/** Zoals de BFF: `GET` zonder cookies, alleen de hint en de client. */
async function eindig(hint, clientId = "nl-portal-backend") {
  const params = new URLSearchParams({ client_id: clientId });
  if (hint !== undefined) params.set("id_token_hint", hint);
  const res = await fetch(`${LOGOUT_URL}?${params}`, { redirect: "manual" });
  await res.arrayBuffer();
  return res.status;
}

async function inloggen() {
  const jar = new Jar();
  const resultaat = await login({ idp: "wallet", username: "jan", password: "jan", jar });
  assert.ok(resultaat.code, `geen code: ${resultaat.pageText ?? resultaat.errorDescription}`);
  return { jar, idToken: (await exchange(resultaat)).id_token };
}

/** Bestaat de Keycloak-sessie nog? `prompt=none` met de cookies van de browser geeft alleen een code als de sessie bestaat. */
async function sessieBestaat(jar) {
  const resultaat = await login({ idp: "wallet", username: "jan", password: "jan", jar, prompt: "none" });
  if (resultaat.code) return true;
  assert.equal(resultaat.error, "login_required");
  return false;
}

describe("end_session van Keycloak met een id_token_hint", () => {
  it("een geldige hint geeft 200 en beëindigt de sessie", async () => {
    const { jar, idToken } = await inloggen();
    assert.equal(await sessieBestaat(jar), true);
    assert.equal(await eindig(idToken), 200);
    assert.equal(await sessieBestaat(jar), false);
  });

  it("een al beëindigde sessie (dezelfde hint opnieuw) geeft 200: de sessie bestaat niet meer", async () => {
    const { jar, idToken } = await inloggen();
    assert.equal(await eindig(idToken), 200);
    assert.equal(await eindig(idToken), 200);
    assert.equal(await sessieBestaat(jar), false);
  });

  it("een hint van een andere sessie beëindigt die sessie, niet de sessie van de browser", async () => {
    const a = await inloggen();
    const b = await inloggen();
    assert.equal(await eindig(b.idToken), 200);
    assert.equal(await sessieBestaat(b.jar), false);
    assert.equal(await sessieBestaat(a.jar), true, "de BFF stuurt de hint van de eigen portaalsessie; een andere sessie blijft ongemoeid");
    await eindig(a.idToken);
  });

  it("een verlopen maar correct ondertekende hint geeft 200 en beëindigt de sessie", async () => {
    await zetLevensduur(3);
    try {
      const { jar, idToken } = await inloggen();
      const { exp, iat } = decodeJwt(idToken);
      assert.equal(exp - iat, 3);
      await new Promise((klaar) => setTimeout(klaar, 6000));
      assert.ok(decodeJwt(idToken).exp < Date.now() / 1000, "het token is verlopen");
      assert.equal(await eindig(idToken), 200);
      assert.equal(await sessieBestaat(jar), false);
    } finally {
      await zetLevensduur(300);
    }
  });

  for (const [naam, maakHint] of [
    ["een rommelhint", () => "rommel"],
    ["een hint in JWT-vorm zonder inhoud", () => "aaa.bbb.ccc"],
    ["een hint met een ongeldige handtekening", (t) => `${t.slice(0, -6)}AAAAAA`],
  ]) {
    it(`${naam} geeft 400 en laat de sessie bestaan`, async () => {
      const { jar, idToken } = await inloggen();
      assert.equal(await eindig(maakHint(idToken)), 400);
      assert.equal(await sessieBestaat(jar), true);
      await eindig(idToken);
    });
  }

  it("een hint met een andere client_id geeft 400 en laat de sessie bestaan", async () => {
    const { jar, idToken } = await inloggen();
    assert.equal(await eindig(idToken, "een-andere-client"), 400);
    assert.equal(await sessieBestaat(jar), true);
    await eindig(idToken);
  });

  it("zonder hint geeft Keycloak 200 maar beëindigt hij niets (de BFF stuurt altijd een hint)", async () => {
    const { jar, idToken } = await inloggen();
    assert.equal(await eindig(undefined), 200);
    assert.equal(await sessieBestaat(jar), true);
    await eindig(idToken);
  });
});
