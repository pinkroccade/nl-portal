// Integratietest van het realm-contract (#1295, ADR 0034): wat komt er in het ID-token en de userinfo van `nl-portal-backend` na een login via een
// DigiD-koppeling (OIDC, de gesimuleerde broker Signicat) en een wallet-koppeling (OIDC, gesimuleerd), met alleen ingebouwde Keycloak-mappers?
// Contract: ID-token met `inlogmiddel` en `acr`; userinfo met `nin` en `nin_type` (het BSN nooit in het ID-token, dat gaat als id_token_hint de browser in).
// `acting_subject_id` is een overgangsclaim tot de BFF op `nin` overgaat (#1294).
import { before, beforeEach, describe, it } from "node:test";
import assert from "node:assert/strict";
import { DIGID, Jar, createPortalUser, decodeJwt, deletePortalUsers, exchange, login, loginForIdToken, portalUsers, removeWalletSimMapper, restoreWalletSimMapper, setDigidSimAcr, userinfo, waitForKeycloak } from "./stack.mjs";

before(async () => {
  await waitForKeycloak();
});

// Een geweigerde login toont een Keycloak-foutpagina (geen wachtwoordformulier, geen code).
const assertGeweigerd = (result) => {
  assert.equal(result.code, null);
  assert.ok(!result.wachtwoordformulier, `terugval op het wachtwoordformulier: ${result.pageText}`);
  assert.match(result.pageText ?? "", /sorry|error|authenticat|identity provider/i, `geen foutpagina van Keycloak: ${result.pageText}`);
};

const afwezig = (waarde) => waarde === undefined || waarde === "";
const EIDAS_HOOG = "http://eidas.europa.eu/LoA/high";

describe("DigiD via OIDC-broker (Signicat, gesimuleerd)", () => {
  beforeEach(() => setDigidSimAcr(DIGID.midden));

  it("zet inlogmiddel en acr in het ID-token en nin en nin_type in de userinfo, het BSN niet in het ID-token", async () => {
    const { idToken, userinfo } = await loginForIdToken({ idp: "digid", username: "jan", password: "jan" });
    assert.equal(idToken.inlogmiddel, "digid");
    assert.equal(idToken.acr, DIGID.midden);
    assert.equal(userinfo.nin, "999990008");
    assert.equal(userinfo.nin_type, "BSN");
    assert.equal(userinfo.acting_subject_id, "999990008", "overgangsclaim tot #1294");
    for (const claim of ["nin", "nin_type", "acting_subject_id"]) assert.ok(afwezig(idToken[claim]), `${claim} staat niet in het ID-token`);
    assert.ok(afwezig(userinfo.legal_subject_id), "vertegenwoordiging is er niet via deze koppeling");
  });

  it("geeft het niveau door dat de broker levert, van Basis tot Hoog", async () => {
    for (const level of ["basis", "midden", "substantieel", "hoog"]) {
      await setDigidSimAcr(DIGID[level]);
      const { idToken } = await loginForIdToken({ idp: "digid", username: "jan", password: "jan" });
      assert.equal(idToken.acr, DIGID[level], level);
    }
  });

  it("stuurt acr_values van de login-start niet vanzelf door: alleen de BFF kan het niveau vragen (de koppeling heeft forwardParameters)", async () => {
    const result = await login({ idp: "digid", username: "jan", password: "jan", acrValues: DIGID.substantieel });
    const naarBroker = result.urls.find((u) => u.includes("/realms/idp-sim/protocol/openid-connect/auth"));
    assert.ok(naarBroker, "geen redirect naar de DigiD-simulator");
    assert.equal(new URL(naarBroker).searchParams.get("acr_values"), DIGID.substantieel);
  });

  it("zet bij de eerste login van een nieuwe gebruiker dezelfde claims", async () => {
    await deletePortalUsers();
    const { idToken, userinfo } = await loginForIdToken({ idp: "digid", username: "maria", password: "maria" });
    assert.equal(idToken.inlogmiddel, "digid");
    assert.equal(userinfo.nin, "999990020");
    assert.equal(userinfo.nin_type, "BSN");
  });
});

describe("Wallet via OIDC-broker", () => {
  it("zet inlogmiddel yivi, het niveau uit de acr van de wallet en het BSN als nin in de userinfo", async () => {
    const { idToken, userinfo } = await loginForIdToken({ idp: "wallet", username: "jan", password: "jan" });
    assert.equal(idToken.inlogmiddel, "yivi");
    assert.equal(idToken.acr, EIDAS_HOOG);
    assert.equal(userinfo.nin, "999990008");
    assert.equal(userinfo.nin_type, "BSN");
    assert.ok(afwezig(idToken.nin), "het BSN staat niet in het ID-token");
  });

  it("geeft DigiD en wallet voor dezelfde burger dezelfde nin, de sleutel voor gegevensaanvragen", async () => {
    const digid = await loginForIdToken({ idp: "digid", username: "jan", password: "jan" });
    const wallet = await loginForIdToken({ idp: "wallet", username: "jan", password: "jan" });
    assert.equal(digid.userinfo.nin, wallet.userinfo.nin);
    assert.notEqual(digid.idToken.sub, wallet.idToken.sub);
  });

  it("stuurt acr_values van de login-start door naar de wallet-koppeling", async () => {
    const result = await login({ idp: "wallet", username: "jan", password: "jan", acrValues: "http://eidas.europa.eu/LoA/substantial" });
    const naarWallet = result.urls.find((u) => u.includes("/realms/idp-sim/protocol/openid-connect/auth"));
    assert.ok(naarWallet, "geen redirect naar de wallet-simulator");
    assert.equal(new URL(naarWallet).searchParams.get("acr_values"), "http://eidas.europa.eu/LoA/substantial");
  });
});

describe("Herauthenticatie in dezelfde Keycloak-sessie", () => {
  // De ingebouwde mapper (oidc-user-session-note-idp-mapper) zet een notitie alleen als de claim er is: een waarde van de eerste login blijft
  // dan staan. Daarom beëindigt de BFF de Keycloak-sessie vóór elke nieuwe login (ADR 0034). Deze test legt dat gedrag vast.
  it("laat acr en nin van de eerdere login staan als dezelfde gebruiker met prompt=login opnieuw inlogt zonder die claims", async () => {
    const jar = new Jar();
    let verwijderd;
    try {
      const eerste = await loginForIdToken({ idp: "wallet", username: "jan", password: "jan", jar });
      assert.equal(eerste.idToken.acr, EIDAS_HOOG);
      verwijderd = await removeWalletSimMapper("acr-eidas");
      const tweede = await login({ idp: "wallet", username: "jan", password: "jan", jar, prompt: "login" });
      assert.ok(tweede.code, `geen code: ${tweede.pageText ?? tweede.errorDescription}`);
      const token = decodeJwt((await exchange(tweede)).id_token);
      assert.equal(token.inlogmiddel, "yivi");
      assert.equal(token.acr, EIDAS_HOOG, "bekend gedrag: de notitie van de eerdere login blijft staan; de BFF logt eerst uit");
    } finally {
      if (verwijderd) await restoreWalletSimMapper(verwijderd);
    }
  });

  it("geeft zonder prompt=login binnen een lopende sessie geen nieuwe login maar het token van de eerdere", async () => {
    const jar = new Jar();
    await setDigidSimAcr(DIGID.midden);
    const eerste = await loginForIdToken({ idp: "digid", username: "maria", password: "maria", jar });
    const tweede = await loginForIdToken({ idp: "digid", username: "maria", password: "maria", jar });
    assert.equal(tweede.idToken.sid, eerste.idToken.sid);
    assert.equal(tweede.idToken.auth_time, eerste.idToken.auth_time);
  });

  it("geeft zonder prompt=login binnen een lopende DigiD-sessie geen nieuwe login: kc_idp_hint=wallet levert inlogmiddel digid", async () => {
    const jar = new Jar();
    await loginForIdToken({ idp: "digid", username: "jan", password: "jan", jar });
    const wallet = await loginForIdToken({ idp: "wallet", username: "jan", password: "jan", jar });
    assert.equal(wallet.idToken.inlogmiddel, "digid");
  });
});

describe("Koppeling van identiteiten en browserflow", () => {
  it("koppelt een tweede inlogmiddel met hetzelfde e-mailadres of dezelfde naam niet aan een bestaande gebruiker", async () => {
    await deletePortalUsers();
    const bestaand = await createPortalUser({ username: "jan", email: "jan@example.invalid", firstName: "Jan", lastName: "Jansen" });
    try {
      const result = await loginForIdToken({ idp: "wallet", username: "jan", password: "jan" });
      if (result.idToken) assert.notEqual(result.idToken.sub, bestaand, "de wallet-login is bij de bestaande gebruiker uitgekomen");
      else assertGeweigerd(result);
    } finally {
      await deletePortalUsers();
    }
  });

  it("geeft elke koppeling een eigen gebruikersnaam: de naam van de IdP-gebruiker is niet de sleutel", async () => {
    await deletePortalUsers();
    await loginForIdToken({ idp: "wallet", username: "jan", password: "jan" });
    await loginForIdToken({ idp: "digid", username: "jan", password: "jan" });
    const namen = (await portalUsers()).map((u) => u.username).sort();
    assert.equal(namen.length, 2);
    assert.match(namen[0], /^digid\./);
    assert.match(namen[1], /^wallet\./);
  });

  it("biedt zonder koppeling in de login-start geen wachtwoordformulier aan", async () => {
    const result = await login({ idp: undefined, username: "jan", password: "jan" });
    assert.equal(result.code, null);
    assert.ok(!result.pages.some((p) => /name="password"/.test(p)), "er is een wachtwoordformulier getoond");
  });
});
