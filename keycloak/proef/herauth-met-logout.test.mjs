// Proef: voorkomt een logout bij Keycloak (end_session) vóór de nieuwe login dat het niveau van de eerdere login blijft staan?
import { before, describe, it } from "node:test";
import assert from "node:assert/strict";
import { Jar, KC, decodeJwt, exchange, login, loginForIdToken, removeWalletSimMapper, restoreWalletSimMapper, setSimUserAttribute, userinfo, waitForKeycloak } from "../integratietest/stack.mjs";

before(waitForKeycloak);
const afwezig = (w) => w === undefined || w === "";

async function eindeSessie(jar, idToken) {
  const url = `${KC}/realms/portal/protocol/openid-connect/logout?id_token_hint=${idToken}&client_id=nl-portal-backend`;
  const res = await fetch(url, { redirect: "manual", headers: { cookie: jar.header(url) } });
  jar.store(res);
  return res.status;
}

describe("Herauthenticatie met logout ertussen", () => {
  it("laat acr en BSN niet staan als de Keycloak-sessie eerst wordt beëindigd", async () => {
    const jar = new Jar();
    let verwijderd;
    try {
      const eerste = await loginForIdToken({ idp: "wallet", username: "jan", password: "jan", jar });
      assert.equal(eerste.idToken.acr, "http://eidas.europa.eu/LoA/high");
      const status = await eindeSessie(jar, eerste.tokens.id_token);
      console.log("logout status", status);
      verwijderd = await removeWalletSimMapper("acr-eidas");
      await setSimUserAttribute("jan", "acting_subject_id", null);
      const tweede = await login({ idp: "wallet", username: "jan", password: "jan", jar, prompt: "login" });
      assert.ok(tweede.code, `geen code: ${tweede.pageText ?? tweede.errorDescription}`);
      const tokens = await exchange(tweede);
      const token = decodeJwt(tokens.id_token);
      const info = await userinfo(tokens.access_token);
      assert.ok(afwezig(token.acr), `niveau blijft staan: ${token.acr}`);
      assert.ok(afwezig(info.acting_subject_id), `BSN blijft staan: ${info.acting_subject_id}`);
    } finally {
      if (verwijderd) await restoreWalletSimMapper(verwijderd);
      await setSimUserAttribute("jan", "acting_subject_id", ["999990008"]);
    }
  });
});
