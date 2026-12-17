// Policy-as-code-check op een realm (#489): toetst de invarianten aan de uitvoer van de generator en aan een export van een draaiende Keycloak.
// Seam: `toetsRealm` (realm + tenant in, lijst bevindingen uit) en `realmUitAdminApi` (admin-API in, dezelfde vorm als een export uit).
import assert from "node:assert/strict";
import { test } from "node:test";
import { maakClientSleutel } from "./clientsleutel.mjs";
import { genereerRealm } from "./realm.mjs";
import { realmUitAdminApi, templateProfielen, toetsRealm } from "./realm-baseline.mjs";

const sleutel = maakClientSleutel().publiek;
const IDP = {
  digid: { authorizationUrl: "https://signicat.example/auth", tokenUrl: "https://signicat.example/token", jwksUrl: "https://signicat.example/jwks", issuer: "https://signicat.example", clientId: "nl-portal-digid" },
  yivi: { authorizationUrl: "https://wallet.example/auth", tokenUrl: "https://wallet.example/token", jwksUrl: "https://wallet.example/jwks", issuer: "https://wallet.example", clientId: "nl-portal" },
};
const BASIS = { oin: "00000099000000000002", naam: "Gemeente Test", domeinen: ["mijn.test.example"], thema: { titel: "Test" } };
const PRD = { ...BASIS, omgevingstype: "productie", inlogmiddelen: ["digid"], minimumNiveau: "substantieel" };
const ACC = { ...BASIS, omgevingstype: "acceptatie", inlogmiddelen: ["digid", "yivi"], minimumNiveau: "midden" };
const maak = (tenant) => genereerRealm({ tenant, realm: "r", brokerUrl: "https://login.example", clientSleutels: [sleutel], idp: IDP });
const kopie = (x) => structuredClone(x);

test("een uit het template gegenereerd productie- en acceptatierealm voldoet aan alle invarianten", () => {
  assert.deepEqual(toetsRealm(maak(PRD), PRD), []);
  assert.deepEqual(toetsRealm(maak(ACC), ACC), []);
});

test("directAccessGrantsEnabled aan op een client wordt gemeld, ook op een tweede client", () => {
  const realm = kopie(maak(PRD));
  realm.clients[0].directAccessGrantsEnabled = true;
  realm.clients.push({ clientId: "extra", enabled: true, directAccessGrantsEnabled: true });
  const b = toetsRealm(realm, PRD);
  assert.equal(b.filter((m) => m.includes("directAccessGrantsEnabled")).length, 2);
});

test("de ingebouwde admin-cli met directe grants wordt gemeld (geen uitzondering meer), ook als de client uitgeschakeld is", () => {
  const realm = kopie(maak(PRD));
  const cli = realm.clients.find((c) => c.clientId === "admin-cli");
  assert.equal(cli.directAccessGrantsEnabled, false, "het template zet admin-cli expliciet uit");
  cli.directAccessGrantsEnabled = true;
  assert.match(toetsRealm(realm, PRD).join("\n"), /client admin-cli: directAccessGrantsEnabled/);
  cli.enabled = false;
  assert.match(toetsRealm(realm, PRD).join("\n"), /client admin-cli: directAccessGrantsEnabled/);
});

test("de directGrantFlow moet een eigen flow zijn die alleen weigert (#488): ontbrekend, ingebouwd of met een andere authenticator wordt gemeld", () => {
  const zonder = kopie(maak(PRD));
  delete zonder.directGrantFlow;
  assert.match(toetsRealm(zonder, PRD).join("\n"), /directGrantFlow.*standaard/);
  const ingebouwd = kopie(maak(PRD));
  ingebouwd.directGrantFlow = "direct grant";
  assert.match(toetsRealm(ingebouwd, PRD).join("\n"), /directGrantFlow.*"direct grant".*niet in het realm/);
  const anders = kopie(maak(PRD));
  anders.authenticationFlows.push({ alias: "toch-wachtwoord", authenticationExecutions: [{ authenticator: "direct-grant-validate-password", requirement: "REQUIRED" }] });
  anders.directGrantFlow = "toch-wachtwoord";
  assert.match(toetsRealm(anders, PRD).join("\n"), /directGrantFlow.*deny-access-authenticator.*direct-grant-validate-password/);
});

test("een lokale gebruiker met credentials wordt gemeld; een gebruiker zonder credentials niet", () => {
  const realm = kopie(maak(PRD));
  realm.users = [{ username: "zonder" }, { username: "met", credentials: [{ type: "password" }] }];
  const b = toetsRealm(realm, PRD);
  assert.equal(b.length, 1);
  assert.match(b[0], /met/);
});

test("een wachtwoordauthenticator in de browserflow of in de first-broker-flow wordt gemeld", () => {
  const realm = kopie(maak(PRD));
  realm.authenticationFlows.push({ alias: "wachtwoord", authenticationExecutions: [{ authenticator: "auth-username-password-form", requirement: "REQUIRED" }] });
  realm.browserFlow = "wachtwoord";
  realm.identityProviders[0].firstBrokerLoginFlowAlias = "wachtwoord";
  const b = toetsRealm(realm, PRD);
  assert.equal(b.filter((m) => /wachtwoordauthenticator/i.test(m)).length, 2);
});

test("een ingebouwde browserflow (niet in het realm gedefinieerd) is een bevinding, want de inhoud is niet toetsbaar", () => {
  const realm = kopie(maak(PRD));
  realm.browserFlow = "browser";
  assert.match(toetsRealm(realm, PRD).join("\n"), /browser.*niet in het realm/i);
});

test("een wachtwoordauthenticator in een subflow telt mee", () => {
  const realm = kopie(maak(PRD));
  realm.authenticationFlows.push(
    { alias: "diep", authenticationExecutions: [{ authenticator: "auth-password-form", requirement: "REQUIRED" }] },
    { alias: "boven", authenticationExecutions: [{ flowAlias: "diep", authenticatorFlow: true, requirement: "ALTERNATIVE" }] },
  );
  realm.browserFlow = "boven";
  assert.match(toetsRealm(realm, PRD).join("\n"), /auth-password-form/);
});

test("de koppelingen moeten precies de inlogmiddelen met een koppeling uit de tenantconfig zijn", () => {
  const extra = kopie(maak(PRD));
  extra.identityProviders.push({ alias: "yivi", firstBrokerLoginFlowAlias: "auto-broker-login" });
  assert.match(toetsRealm(extra, PRD).join("\n"), /yivi/);
  const mist = kopie(maak(ACC));
  mist.identityProviders = mist.identityProviders.filter((i) => i.alias !== "yivi");
  assert.match(toetsRealm(mist, ACC).join("\n"), /yivi/);
});

test("registratie aan wordt gemeld", () => {
  const realm = kopie(maak(PRD));
  realm.registrationAllowed = true;
  assert.match(toetsRealm(realm, PRD).join("\n"), /registrationAllowed/);
});

test("een perf-client wordt gemeld", () => {
  const realm = kopie(maak(PRD));
  realm.clients.push({ clientId: "nl-portal-perf", enabled: true, directAccessGrantsEnabled: false });
  assert.match(toetsRealm(realm, PRD).join("\n"), /perf/);
});

test("een SSO-idle van meer dan 15 minuten bij DigiD wordt gemeld, 15 minuten niet", () => {
  const realm = kopie(maak(PRD));
  realm.ssoSessionIdleTimeout = 900;
  assert.deepEqual(toetsRealm(realm, PRD), []);
  realm.ssoSessionIdleTimeout = 901;
  assert.match(toetsRealm(realm, PRD).join("\n"), /ssoSessionIdleTimeout/);
});

test("gebruikersnaam in de tenantconfig van een productietenant wordt gemeld, ook zonder realm", () => {
  const b = toetsRealm(null, { ...PRD, inlogmiddelen: ["digid", "gebruikersnaam"] });
  assert.match(b.join("\n"), /gebruikersnaam/);
});

test("het testinlogmiddel gebruikersnaam mag in acceptatie een wachtwoordflow houden; een lokale gebruiker met credentials blijft verboden", () => {
  const tenant = { ...ACC, inlogmiddelen: ["gebruikersnaam", "digid"] };
  const realm = kopie(maak(tenant));
  assert.deepEqual(toetsRealm(realm, tenant), []);
  realm.users = [{ username: "burger", credentials: [{ type: "password" }] }];
  assert.equal(toetsRealm(realm, tenant).length, 1);
});

test("ontwikkeling mag demo-gebruikers hebben, maar niet de universele schendingen", () => {
  const dev = { ...BASIS, omgevingstype: "ontwikkeling", inlogmiddelen: ["gebruikersnaam"], minimumNiveau: "basis" };
  const realm = genereerRealm({ tenant: dev, realm: "r", brokerUrl: "http://localhost:8082", clientSleutels: [sleutel] });
  assert.ok(realm.users.some((u) => u.credentials?.length));
  assert.deepEqual(toetsRealm(realm, dev), []);
  realm.clients[0].directAccessGrantsEnabled = true;
  assert.equal(toetsRealm(realm, dev).length, 1);
});

test("templateProfielen levert acceptatie- en productieprofielen die een realm geven en voldoen", () => {
  const profielen = templateProfielen();
  assert.ok(profielen.some((p) => p.tenant.omgevingstype === "productie"));
  assert.ok(profielen.some((p) => p.tenant.omgevingstype === "acceptatie"));
  for (const p of profielen) assert.deepEqual(toetsRealm(p.realm, p.tenant), [], p.naam);
});

test("realmUitAdminApi bouwt uit de admin-API dezelfde vorm als een export en vindt de schendingen", async () => {
  const schoon = maak(PRD);
  const flows = schoon.authenticationFlows;
  const antwoorden = {
    "/admin/realms/r": { realm: "r", registrationAllowed: true, ssoSessionIdleTimeout: 900, browserFlow: "alleen-koppelingen", directGrantFlow: "direct grant" },
    "/admin/realms/r/clients": [{ clientId: "nl-portal-backend", enabled: true, directAccessGrantsEnabled: true }, { clientId: "admin-cli", enabled: true, directAccessGrantsEnabled: true }],
    "/admin/realms/r/identity-provider/instances": schoon.identityProviders,
    "/admin/realms/r/authentication/flows": flows.map(({ authenticationExecutions, ...f }) => f),
    "/admin/realms/r/users": [{ id: "1", username: "u" }],
    "/admin/realms/r/users/1/credentials": [{ type: "password" }],
  };
  for (const f of flows) antwoorden[`/admin/realms/r/authentication/flows/${f.alias}/executions`] = f.authenticationExecutions.map((e) => ({ providerId: e.authenticator, requirement: e.requirement }));
  const haal = async (url, opties) => {
    assert.equal(opties.headers.Authorization, "Bearer t");
    const pad = new URL(url).pathname;
    if (!(pad in antwoorden)) return { ok: false, status: 404, json: async () => ({}) };
    return { ok: true, status: 200, json: async () => antwoorden[pad] };
  };
  const realm = await realmUitAdminApi({ basisUrl: "https://kc.example", realm: "r", token: "t", haal });
  const b = toetsRealm(realm, PRD).join("\n");
  assert.match(b, /registrationAllowed/);
  assert.match(b, /client nl-portal-backend: directAccessGrantsEnabled/);
  assert.match(b, /client admin-cli: directAccessGrantsEnabled/);
  assert.match(b, /directGrantFlow/);
  assert.match(b, /credentials/);
});

test("realmUitAdminApi faalt luid als de admin-API niet antwoordt", async () => {
  const haal = async () => ({ ok: false, status: 403, json: async () => ({}) });
  await assert.rejects(realmUitAdminApi({ basisUrl: "https://kc.example", realm: "r", token: "t", haal }), /403/);
});

// Open Formulieren (#495): SSO en single logout binnen de realm, onder de voorwaarden van DigiD Eenmalig inloggen.
const metOpenFormulieren = (tenant) => genereerRealm({ tenant, realm: "r", brokerUrl: "https://login.example", clientSleutels: [sleutel], idp: IDP, openFormulieren: { domeinen: ["formulieren.test.example"] } });
const ofClient = (realm) => realm.clients.find((c) => c.clientId === "open-formulieren");

test("een realm met de client open-formulieren uit het template voldoet aan alle invarianten", () => {
  assert.deepEqual(toetsRealm(metOpenFormulieren(PRD), PRD), []);
  assert.deepEqual(toetsRealm(metOpenFormulieren(ACC), ACC), []);
});

test("open-formulieren zonder back-channel-logout, zonder sessie, publiek, zonder PKCE of met een wildcard-redirect wordt gemeld", () => {
  const schendingen = [
    [(c) => delete c.attributes["backchannel.logout.url"], /backchannel\.logout\.url/],
    [(c) => (c.attributes["backchannel.logout.session.required"] = "false"), /session\.required/],
    [(c) => (c.publicClient = true), /vertrouwelijk/],
    [(c) => (c.attributes["pkce.code.challenge.method"] = ""), /PKCE/],
    [(c) => (c.redirectUris = ["https://formulieren.test.example/*"]), /wildcard/],
    [(c) => (c.implicitFlowEnabled = true), /implicit/],
    [(c) => (c.directAccessGrantsEnabled = true), /directAccessGrantsEnabled/],
  ];
  for (const [maakKapot, verwacht] of schendingen) {
    const realm = kopie(metOpenFormulieren(PRD));
    maakKapot(ofClient(realm));
    assert.match(toetsRealm(realm, PRD).join("\n"), verwacht);
  }
});

test("de SSO-idle van 15 minuten geldt ook met Open Formulieren: een langere idle bij DigiD wordt gemeld", () => {
  const realm = kopie(metOpenFormulieren(PRD));
  assert.equal(realm.ssoSessionIdleTimeout, 900);
  realm.ssoSessionIdleTimeout = 1800;
  assert.match(toetsRealm(realm, PRD).join("\n"), /ssoSessionIdleTimeout/);
});
