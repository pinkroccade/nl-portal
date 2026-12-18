// Test van de lokale DigiD-simulator (#492): het gegenereerde realm, de testgebruikers en de koppeling met het tenantrealm.
import assert from "node:assert/strict";
import { test } from "node:test";
import { DEV_BROKER_URL } from "../dev-setup.mjs";
import { SIM_REALM, genereerDigidSim, simKoppeling } from "./digid-sim.mjs";
import { DIGID_NIVEAU } from "./realm.mjs";

const sim = (extra = {}) => genereerDigidSim({ omgevingstype: "ontwikkeling", brokerUrl: DEV_BROKER_URL, realms: ["nlportal", "00000099000000000002"], clientSecret: "geheim", ...extra });

/** De elfproef van een BSN (zoals `Inlogbeslisser.geldigBsn`): 9x1 + 8x2 + ... + 2x8 - 1x9 is deelbaar door 11. */
const elfproef = (nummer) => /^[0-9]{9}$/.test(nummer) && [...nummer].reduce((som, c, i) => som + Number(c) * (i === 8 ? -1 : 9 - i), 0) % 11 === 0 && nummer !== "000000000";

test("alleen ontwikkeling: een ander omgevingstype weigert", () => {
  for (const type of ["test", "acceptatie", "productie", undefined]) assert.throws(() => sim({ omgevingstype: type }), /alleen toegestaan in ontwikkeling/);
});

test("zonder tenantrealm is er niets om te simuleren", () => {
  assert.throws(() => sim({ realms: [] }), /minstens één tenantrealm/);
});

test("een OIDC-client per tenantrealm: redirect-URI van de koppeling digid, PKCE, de vier niveaus als acr en nin plus nin_type in het ID-token", () => {
  const realm = sim();
  assert.equal(realm.realm, SIM_REALM);
  assert.deepEqual(realm.clients.map((c) => c.clientId), ["digid-nlportal", "digid-00000099000000000002"]);
  const namen = ["nlportal", "00000099000000000002"];
  realm.clients.forEach((c, i) => {
    assert.equal(c.protocol, "openid-connect");
    assert.equal(c.secret, "geheim");
    assert.equal(c.publicClient, false);
    assert.equal(c.directAccessGrantsEnabled, false);
    assert.deepEqual(c.redirectUris, [`${DEV_BROKER_URL}/realms/${namen[i]}/broker/digid/endpoint`]);
    assert.equal(c.attributes["pkce.code.challenge.method"], "S256");
    assert.deepEqual(Object.keys(JSON.parse(c.attributes["acr.loa.map"])), Object.values(DIGID_NIVEAU), "de volgorde van de niveaus is Basis < Midden < Substantieel < Hoog");
    assert.deepEqual(Object.values(JSON.parse(c.attributes["acr.loa.map"])), [1, 2, 3, 4]);
    assert.equal(c.attributes["default.acr.values"], DIGID_NIVEAU.basis);
    const nin = c.protocolMappers.find((m) => m.name === "nin");
    assert.equal(nin.config["user.attribute"], "nin");
    assert.equal(nin.config["id.token.claim"], "true");
    const type = c.protocolMappers.find((m) => m.name === "nin-type");
    assert.equal(type.config["claim.value"], "BSN");
  });
});

test("zonder clientgeheim geen simulator", () => {
  assert.throws(() => sim({ clientSecret: "" }), /clientgeheim/);
});

test("testgebruikers: BSN als nin zonder prefix en met geldige elfproef; alleen `ongeldig` heeft er bewust een die faalt", () => {
  const gebruikers = sim().users;
  assert.deepEqual(gebruikers.map((u) => u.username), ["merel", "martin", "vera", "lieke", "stijn", "hugo", "pieter", "ongeldig", "petra", "fenna", "tim", "leon"]);
  for (const u of gebruikers) {
    const [waarde] = u.attributes.nin;
    assert.match(waarde, /^[0-9]{9}$/, `${u.username}: Signicat levert het kale BSN`);
    assert.equal(elfproef(waarde), u.username !== "ongeldig", u.username);
    assert.equal(u.credentials[0].value, u.username, "wachtwoord is de gebruikersnaam, alleen lokaal");
    assert.equal(u.attributes.legal_subject_id, undefined, "DigiD Machtigen is niet gesimuleerd: de BFF weigert het nog");
  }
});

test("de koppeling wijst naar de OIDC-endpoints van de simulator met de client van het tenantrealm", () => {
  const koppeling = simKoppeling({ brokerUrl: DEV_BROKER_URL, realm: "nlportal" });
  const basis = `${DEV_BROKER_URL}/realms/${SIM_REALM}`;
  assert.deepEqual(koppeling, {
    authorizationUrl: `${basis}/protocol/openid-connect/auth`,
    tokenUrl: `${basis}/protocol/openid-connect/token`,
    jwksUrl: `${basis}/protocol/openid-connect/certs`,
    issuer: basis,
    clientId: "digid-nlportal",
    scope: "openid",
  });
});
