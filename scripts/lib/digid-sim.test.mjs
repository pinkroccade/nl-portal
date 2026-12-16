// Test van de lokale DigiD-simulator (#492): het gegenereerde realm, de testgebruikers en de koppeling met het tenantrealm.
import assert from "node:assert/strict";
import { X509Certificate, createPrivateKey, createSign, createVerify } from "node:crypto";
import { test } from "node:test";
import { DEV_BROKER_URL } from "../dev-setup.mjs";
import { SIM_REALM, genereerDigidSim, maakSimSleutel, simKoppeling } from "./digid-sim.mjs";
import { DIGID_NIVEAU } from "./realm.mjs";

const sleutel = maakSimSleutel();
const sim = (extra = {}) => genereerDigidSim({ omgevingstype: "ontwikkeling", brokerUrl: DEV_BROKER_URL, realms: ["nlportal", "00000099000000000002"], sleutel, ...extra });

/** De elfproef van een BSN (zoals `Inlogbeslisser.geldigBsn`): 9x1 + 8x2 + ... + 2x8 - 1x9 is deelbaar door 11. */
const elfproef = (nummer) => /^[0-9]{9}$/.test(nummer) && [...nummer].reduce((som, c, i) => som + Number(c) * (i === 8 ? -1 : 9 - i), 0) % 11 === 0 && nummer !== "000000000";

test("alleen ontwikkeling: een ander omgevingstype weigert", () => {
  for (const type of ["test", "acceptatie", "productie", undefined]) assert.throws(() => sim({ omgevingstype: type }), /alleen toegestaan in ontwikkeling/);
});

test("zonder tenantrealm is er niets om te simuleren", () => {
  assert.throws(() => sim({ realms: [] }), /minstens één tenantrealm/);
});

test("een SAML-client per tenantrealm: entityId en ACS van de koppeling digid, ondertekende assertion en de vier niveaus", () => {
  const realm = sim();
  assert.equal(realm.realm, SIM_REALM);
  assert.deepEqual(realm.clients.map((c) => c.clientId), [`${DEV_BROKER_URL}/realms/nlportal`, `${DEV_BROKER_URL}/realms/00000099000000000002`]);
  for (const c of realm.clients) {
    const acs = `${c.clientId}/broker/digid/endpoint`;
    assert.equal(c.protocol, "saml");
    assert.deepEqual(c.redirectUris, [acs]);
    assert.equal(c.attributes.saml_assertion_consumer_url_post, acs);
    assert.equal(c.attributes["saml.assertion.signature"], "true");
    assert.equal(c.attributes["saml.authnstatement"], "true");
    assert.deepEqual(Object.keys(JSON.parse(c.attributes["acr.loa.map"])), Object.values(DIGID_NIVEAU), "de volgorde van de niveaus is Basis < Midden < Substantieel < Hoog");
    assert.deepEqual(Object.values(JSON.parse(c.attributes["acr.loa.map"])), [1, 2, 3, 4]);
    assert.deepEqual(c.protocolMappers.map((m) => m.config["attribute.name"]), ["urn:nl-eid-gdi:1.0:ActingSubjectID", "urn:nl-eid-gdi:1.0:LegalSubjectID"]);
  }
});

test("testgebruikers: BSN met sectorprefix en geldige elfproef; alleen `ongeldig` heeft er bewust een die faalt", () => {
  const gebruikers = sim().users;
  assert.deepEqual(gebruikers.map((u) => u.username), ["merel", "martin", "vera", "lieke", "stijn", "hugo", "pieter", "ongeldig", "petra", "fenna", "tim", "leon"]);
  for (const u of gebruikers) {
    const [waarde] = u.attributes.acting_subject_id;
    assert.match(waarde, /^s00000000[:][0-9]{9}$/, `${u.username}: de NameID-vorm van DigiD`);
    assert.equal(elfproef(waarde.slice("s00000000:".length)), u.username !== "ongeldig", u.username);
    assert.equal(u.credentials[0].value, u.username, "wachtwoord is de gebruikersnaam, alleen lokaal");
    assert.equal(u.attributes.legal_subject_id, undefined, "DigiD Machtigen is niet gesimuleerd: de BFF weigert het nog");
  }
});

test("de koppeling pint het certificaat van het sleutelpaar dat de simulator gebruikt", () => {
  const koppeling = simKoppeling({ brokerUrl: DEV_BROKER_URL, sleutel });
  assert.equal(koppeling.singleSignOnServiceUrl, `${DEV_BROKER_URL}/realms/${SIM_REALM}/protocol/saml`);
  assert.equal(koppeling.idpEntityId, `${DEV_BROKER_URL}/realms/${SIM_REALM}`);
  const [component] = sim().components["org.keycloak.keys.KeyProvider"];
  assert.deepEqual(component.config.certificate, [koppeling.signingCertificate]);
  // Het certificaat en de private sleutel horen bij elkaar: een handtekening met de ene is te controleren met de andere.
  const cert = new X509Certificate(Buffer.from(koppeling.signingCertificate, "base64"));
  const prive = createPrivateKey({ key: Buffer.from(component.config.privateKey[0], "base64"), format: "der", type: "pkcs8" });
  const handtekening = createSign("sha256").update("assertion").sign(prive);
  assert.ok(createVerify("sha256").update("assertion").verify(cert.publicKey, handtekening));
  assert.ok(new Date(cert.validTo) > new Date(Date.now() + 365 * 86_400_000), "het certificaat verloopt niet binnen een jaar");
});
