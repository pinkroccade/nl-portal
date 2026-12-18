// Statische realmtest (#505, seam 3 van epic #499): toetst de realms die het ene template per tenant oplevert.
// De test kijkt naar het gegenereerde realm, niet naar het template of de generator.
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { DEV_BROKER_URL, TENANTS_MAP } from "../dev-setup.mjs";
import { maakClientSleutel } from "./clientsleutel.mjs";
import { BACKCHANNEL_LOGOUT_PAD, DIGID_NIVEAU, duurInSeconden, genereerRealm } from "./realm.mjs";
import { leesTenantbestanden } from "./tenantbestand.mjs";

const sleutel = maakClientSleutel();
const OIN = "00000099000000000001";

// De demo-tenants uit het repo (`docker-compose/imports/tenants`), gelezen zoals `dev:setup` ze leest: de realmtest toetst dus
// ook het tenantbestand en `base.yaml`, niet alleen een kopie ervan.
const REPO = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const DEMO_TENANTS = leesTenantbestanden(join(REPO, TENANTS_MAP));
// Het demo-tenantbestand heeft ook digid (de lokale simulator, #492); de meeste tests hier gaan over de tenant met alleen het testinlogmiddel.
const [DEMO] = DEMO_TENANTS;
const DEV = { ...DEMO, inlogmiddelen: ["gebruikersnaam"] };
const OTA = { ...DEV, omgevingstype: "test", domeinen: ["mijn.test.example"] };
const ACC = { oin: OIN, naam: "Gemeente De Bosrand", omgevingstype: "acceptatie", domeinen: ["mijn.debosrand.example"], thema: { titel: "Mijn De Bosrand" }, inlogmiddelen: ["digid", "yivi"], minimumNiveau: "midden" };
const PRD = { ...ACC, omgevingstype: "productie", inlogmiddelen: ["digid"], minimumNiveau: "substantieel" };
const PRD_WALLET = { ...PRD, inlogmiddelen: ["digid", "yivi"] };
const DEV_VERID = { ...DEV, inlogmiddelen: ["gebruikersnaam", "yivi"] };
/** Yivi via de broker Ver.iD (#676): de koppelingsgegevens zijn vast, alleen de broker wordt gekozen. */
const IDP_VERID = { yivi: { broker: "verid" } };

const IDP = {
  digid: { authorizationUrl: "https://signicat.example/auth", tokenUrl: "https://signicat.example/token", jwksUrl: "https://signicat.example/jwks", issuer: "https://signicat.example", clientId: "nl-portal-digid" },
  yivi: { authorizationUrl: "https://wallet.example/auth", tokenUrl: "https://wallet.example/token", jwksUrl: "https://wallet.example/jwks", issuer: "https://wallet.example", clientId: "nl-portal" },
};
const basis = (tenant, extra = {}) => ({
  tenant,
  realm: "nlportal",
  brokerUrl: tenant.omgevingstype === "ontwikkeling" ? DEV_BROKER_URL : "https://login.example",
  clientSleutels: [sleutel.publiek],
  idp: tenant === DEV_VERID ? IDP_VERID : IDP,
  ...extra,
});
const realm = (tenant, extra) => genereerRealm(basis(tenant, extra));

const client = (r, id) => r.clients.find((c) => c.clientId === id);
const noteMappers = (c) => c.protocolMappers.filter((m) => m.protocolMapper === "oidc-usersessionmodel-note-mapper");
/** De ingebouwde mapper (ADR 0034): de notitie heet als de claim; `claims` is een JSON-lijst van {key, value}. */
const INGEBOUWD = "oidc-user-session-note-idp-mapper";
const gezetteNotities = (m) => (m.identityProviderMapper === INGEBOUWD ? JSON.parse(m.config.claims).map((c) => c.key) : [m.config.note ?? m.config.attribute].filter(Boolean));
const idpMappers = (r, alias) => r.identityProviderMappers.filter((m) => m.identityProviderAlias === alias);
const ALLE = {
  ...Object.fromEntries(DEMO_TENANTS.map((t) => [`demo-tenant ${t.oin}`, t])),
  "demo met Ver.iD": DEV_VERID,
  acceptatie: ACC,
  productie: PRD,
  "productie met wallet": PRD_WALLET,
};
const NIET_DEV = { acceptatie: ACC, test: OTA, productie: PRD, "productie met wallet": PRD_WALLET };

for (const [naam, tenant] of Object.entries(ALLE)) {
  test(`${naam}: de enige client is nl-portal-backend (geen SPA-client, geen m2m-client); accountconsole staat uit`, () => {
    const r = realm(tenant);
    // admin-cli is de ingebouwde client van Keycloak; het template zet hem alleen expliciet zonder directe grants (#488).
    const aan = r.clients.filter((c) => c.enabled !== false && c.clientId !== "admin-cli").map((c) => c.clientId);
    assert.deepEqual(aan, ["nl-portal-backend"]);
    assert.equal(client(r, "admin-cli").directAccessGrantsEnabled, false, "admin-cli");
    assert.ok(!(r.clientScopes ?? []).some((sc) => sc.name === "aanvrager"), "de scope aanvrager hoorde bij de token exchange");
    for (const id of ["account", "account-console"]) assert.equal(client(r, id).enabled, false, id);
  });

  test(`${naam}: nl-portal-backend gebruikt private_key_jwt met PS256, PKCE S256, at+jwt en exacte URI's`, () => {
    const r = realm(tenant);
    const c = client(r, "nl-portal-backend");
    assert.equal(c.publicClient, false);
    assert.equal(c.clientAuthenticatorType, "client-jwt");
    assert.equal(c.secret, undefined);
    assert.equal(c.standardFlowEnabled, true);
    for (const vlag of ["implicitFlowEnabled", "directAccessGrantsEnabled", "serviceAccountsEnabled"]) assert.equal(c[vlag], false, vlag);
    assert.equal(c.attributes["token.endpoint.auth.signing.alg"], "PS256");
    // Het ID-token is RS256 en de client (BffNamen.ID_TOKEN_ALGORITME) verwacht dat expliciet (#551); gelijk aan het standaardalgoritme van het realm.
    assert.equal(c.attributes["id.token.signed.response.alg"], "RS256");
    assert.equal(c.attributes["id.token.signed.response.alg"], realm(tenant).defaultSignatureAlgorithm);
    assert.equal(c.attributes["pkce.code.challenge.method"], "S256");
    assert.equal(c.attributes["access.token.header.type.rfc9068"], "true");
    assert.equal(c.attributes["use.jwks.string"], "true");
    assert.ok(Number(c.attributes["token.endpoint.auth.signing.max.exp"]) <= 60);
    const jwks = JSON.parse(c.attributes["jwks.string"]);
    assert.deepEqual(jwks.keys.map((k) => [k.kid, k.alg, k.use, k.kty]), [[sleutel.kid, "PS256", "sig", "RSA"]]);
    assert.equal(jwks.keys[0].d, undefined, "de private sleutel hoort nooit in het realm");
    const origins = tenant.domeinen.map((domein) => (tenant.omgevingstype === "ontwikkeling" ? `http://${domein}:3000` : `https://${domein}`));
    assert.deepEqual(c.redirectUris, origins.map((origin) => `${origin}/login/oauth2/code/${tenant.oin}`));
    assert.equal(c.attributes["post.logout.redirect.uris"], origins.map((origin) => `${origin}/`).join("##"));
    // Een wildcard in een redirect-URI laat een andere host of een ander pad de code ontvangen; de back-channel-URL staat verderop in deze test.
    for (const uri of [...c.redirectUris, ...c.attributes["post.logout.redirect.uris"].split("##")]) assert.doesNotMatch(uri, /[*+]/, uri);
    assert.deepEqual(c.webOrigins, []);
  });

  test(`${naam}: de scope acr is van nl-portal-backend af en de client-mappers zetten de notities als claim in het ID-token`, () => {
    const c = client(realm(tenant), "nl-portal-backend");
    assert.ok(!c.defaultClientScopes.includes("acr"));
    assert.ok(!(c.optionalClientScopes ?? []).includes("acr"));
    const notities = noteMappers(c).map((m) => m.config["user.session.note"]).sort();
    assert.deepEqual(notities, ["acr", "inlogmiddel", "nin", "nin.identifier", "nin_type"]);
    for (const m of noteMappers(c)) {
      assert.equal(m.protocolMapper, "oidc-usersessionmodel-note-mapper");
      assert.equal(m.config["access.token.claim"], "false");
      // Elke BSN-claim (nin, nin_type, ) staat alleen in userinfo: het ID-token gaat als id_token_hint de browser in.
      const bsn = ["nin", "nin.identifier", "nin_type"].includes(m.config["user.session.note"]);
      assert.equal(m.config["id.token.claim"], String(!bsn), m.name);
      assert.equal(m.config["userinfo.token.claim"], String(bsn), m.name);
    }
  });

  test(`${naam}: elke koppeling heeft een mapper voor elke notitie die een client-mapper leest, en er is geen identiteitskoppeling`, () => {
    const r = realm(tenant);
    // Per claim die de client uitgeeft: minstens één notitie die erin uitkomt moet door de koppeling gezet worden. Een koppeling levert geen
    // legal_subject_id (vertegenwoordiging is er niet; een afwezige claim zet bij de ingebouwde mapper geen notitie).
    const perClaim = Map.groupBy(noteMappers(client(r, "nl-portal-backend")), (m) => m.config["claim.name"]);
    for (const idp of r.identityProviders) {
      const gezet = idpMappers(r, idp.alias).flatMap(gezetteNotities);
      for (const [claim, mappers] of perClaim) {
        assert.ok(mappers.some((m) => gezet.includes(m.config["user.session.note"])), `${idp.alias}: geen mapper voor de claim ${claim}`);
      }
      assert.equal(idp.linkOnly, false);
      assert.equal(idp.storeToken, false);
      assert.equal(idp.trustEmail, false);
      assert.equal(idp.firstBrokerLoginFlowAlias, "auto-broker-login");
      assert.equal(idp.config.syncMode, "FORCE");
    }
    const flow = r.authenticationFlows.find((f) => f.alias === "auto-broker-login");
    assert.deepEqual(flow.authenticationExecutions.map((e) => [e.authenticator, e.userSetupAllowed]), [["idp-create-user-if-unique", false]]);
  });

  test(`${naam}: realm-instellingen zijn dicht (geen registratie, geen wachtwoordherstel) en sessies zijn niet langer dan het portaal`, () => {
    const r = realm(tenant);
    assert.equal(r.registrationAllowed, false);
    assert.equal(r.resetPasswordAllowed, false);
    assert.equal(r.rememberMe, false);
    assert.equal(r.sslRequired, tenant.omgevingstype === "ontwikkeling" ? "external" : "all");
    assert.equal(r.ssoSessionIdleTimeout, 15 * 60);
    assert.equal(r.ssoSessionMaxLifespan, 8 * 60 * 60);
    assert.equal(r.defaultSignatureAlgorithm, "RS256");
  });

  test(`${naam}: het gebruikersprofiel eist niets van een gebruiker die via een koppeling binnenkomt (geen e-mail, naam of authenticationMethod)`, () => {
    const [profiel] = realm(tenant).components["org.keycloak.userprofile.UserProfileProvider"];
    const config = JSON.parse(profiel.config["kc.user.profile.config"][0]);
    for (const attribuut of config.attributes) assert.equal(attribuut.required, undefined, `${attribuut.name} is verplicht`);
    assert.deepEqual(config.attributes.map((a) => a.name), ["username", "email", "firstName", "lastName"]);
    // Een gebruikersnaam als digid.s00000000:999990008 mag niet op een tekencontrole stranden.
    assert.deepEqual(Object.keys(config.attributes.find((a) => a.name === "username").validations ?? {}), ["length"]);
    // Buiten ontwikkeling kan niemand een gebruikersattribuut schrijven dat een claim kan worden (B-M1).
    assert.equal(config.unmanagedAttributePolicy, tenant.omgevingstype === "ontwikkeling" ? "ADMIN_EDIT" : "ADMIN_VIEW");
  });

  test(`${naam}: er staat geen geheim in het realm; geheimen verwijzen naar kcc-substitutie`, () => {
    const tekst = JSON.stringify(realm(tenant));
    assert.doesNotMatch(tekst, /\{\{[A-Za-z0-9_.]+\}\}/, "onopgeloste placeholder");
    assert.equal(tekst.includes(sleutel.prive.d), false);
    for (const m of tekst.matchAll(/"(secret|clientSecret)":"([^"]*)"/g)) assert.match(m[2], /^\$\(env:[A-Z0-9_]+\)$/, `${m[1]} moet een substitutie zijn`);
  });
}

test("een tenant met kortere sessietijden krijgt die in de SSO-tijden van het realm", () => {
  const r = realm({ ...ACC, sessie: { inactiviteit: "PT10M", absoluut: "PT2H" } });
  assert.equal(r.ssoSessionIdleTimeout, 600);
  assert.equal(r.ssoSessionMaxLifespan, 7200);
});

test("tijdens sleutelrotatie staan beide publieke sleutels in de JWKS", () => {
  const tweede = maakClientSleutel();
  const jwks = JSON.parse(client(realm(ACC, { clientSleutels: [sleutel.publiek, tweede.publiek] }), "nl-portal-backend").attributes["jwks.string"]);
  assert.deepEqual(jwks.keys.map((k) => k.kid), [sleutel.kid, tweede.kid]);
});

test("er is geen SPA-client, geen m2m-client en geen token exchange meer, ook niet in ontwikkeling (de BFF van #506)", () => {
  const r = realm(DEV);
  assert.equal(client(r, "nl-portal"), undefined);
  assert.equal(client(r, "nl-portal-m2m"), undefined);
  assert.ok(!JSON.stringify(r).includes("standard.token.exchange.enabled"));
  assert.ok(!JSON.stringify(r).includes("KEYCLOAK_M2M_CLIENT_SECRET"));
});

/** De clientmappers van het fragment gebruikersnaam: de naam zegt waar de waarde vandaan komt (`-uit-gebruikersattribuut` of `-vast`). */
const GEBRUIKERSNAAM_MAPPER = /-uit-gebruikersattribuut$|-vast$/;

test("de testgebruiker krijgt inlogmiddel test, niveau Basis en zijn BSN op dezelfde claims als de koppelingen", () => {
  const r = realm(DEV);
  const burger = r.users.find((u) => u.username === "burger");
  assert.deepEqual(burger.attributes, { bsn: ["999993847"], inlogmiddel: ["gebruikersnaam"], acr: ["basis"] });
  const mappers = Object.fromEntries(client(r, "nl-portal-backend").protocolMappers.filter((m) => GEBRUIKERSNAAM_MAPPER.test(m.name)).map((m) => [m.name, m.config]));
  assert.equal(mappers["inlogmiddel-uit-gebruikersattribuut"]["claim.name"], "inlogmiddel");
  assert.equal(mappers["acr-uit-gebruikersattribuut"]["claim.name"], "acr");
  assert.equal(mappers["nin-uit-gebruikersattribuut"]["claim.name"], "nin");
  assert.equal(mappers["nin-type-vast"]["claim.value"], "BSN");
  for (const [naam, m] of Object.entries(mappers)) {
    const bsn = naam === "nin-uit-gebruikersattribuut" || naam === "nin-type-vast";
    assert.equal(m["id.token.claim"], String(!bsn), naam);
    assert.equal(m["access.token.claim"], "false", naam);
    assert.equal(m["userinfo.token.claim"], String(bsn), naam);
  }
});

for (const [naam, tenant] of [
  ["zonder testinlogmiddel", { ...DEV, inlogmiddelen: ["digid"] }],
  ["acceptatie", ACC],
  ["productie", PRD],
]) {
  test(`B-M1, ${naam}: geen test-mappers die claims uit gebruikersattributen schrijven`, () => {
    const r = realm(tenant);
    const namen = client(r, "nl-portal-backend").protocolMappers.map((m) => m.name);
    assert.deepEqual(namen.filter((n) => GEBRUIKERSNAAM_MAPPER.test(n)), []);
    assert.ok(!client(r, "nl-portal-backend").protocolMappers.some((m) => m.protocolMapper === "oidc-usermodel-attribute-mapper"));
    assert.equal(r.users, undefined, "geen demo-gebruikers");
  });
}

// --- Testinlogmiddel: alleen in niet-productie ---

test("dev: het testinlogmiddel geeft de standaard browserflow en de demo-gebruikers; geen koppelingen", () => {
  const r = realm(DEV);
  assert.equal(r.browserFlow, "browser");
  assert.deepEqual(r.users.map((u) => u.username).sort(), ["burger"]);
  for (const u of r.users) assert.equal(u.credentials.length, 1);
  assert.deepEqual(r.identityProviders, []);
});

for (const [naam, tenant] of Object.entries({ acceptatie: ACC, productie: PRD, "productie met wallet": PRD_WALLET })) {
  test(`${naam}: zonder testinlogmiddel geen lokale login: geen gebruikers, geen wachtwoordformulier`, () => {
    const r = realm(tenant);
    assert.equal(r.browserFlow, "alleen-koppelingen");
    assert.deepEqual(r.users ?? [], []);
    const flow = r.authenticationFlows.find((f) => f.alias === r.browserFlow);
    assert.deepEqual(flow.authenticationExecutions.map((e) => e.authenticator), ["auth-cookie", "identity-provider-redirector"]);
    assert.ok(!JSON.stringify(flow).includes("username-password-form"));
    assert.ok(!JSON.stringify(r).includes('"password"'), "geen wachtwoordreferentie in het realm");
  });
}

test("een productie-realm met gebruikersnaam en wachtwoord wordt niet gegenereerd", () => {
  assert.throws(() => realm({ ...PRD, inlogmiddelen: ["digid", "gebruikersnaam"] }), /gebruikersnaam.*productie/i);
});

// --- Koppelingen per ingeschakeld inlogmiddel ---

test("alleen de koppelingen van ingeschakelde inlogmiddelen staan in het realm", () => {
  assert.deepEqual(realm(PRD).identityProviders.map((i) => i.alias), ["digid"]);
  assert.deepEqual(realm(PRD_WALLET).identityProviders.map((i) => i.alias).sort(), ["digid", "yivi"]);
  assert.deepEqual(realm(DEV).identityProviders, []);
});

test("DigiD (OIDC via Signicat): code-flow met PKCE S256, gevalideerde handtekening, scope nin, acr_values doorgegeven, geen geheim in het realm", () => {
  const digid = realm(PRD).identityProviders.find((i) => i.alias === "digid");
  assert.equal(digid.providerId, "oidc");
  assert.equal(digid.config.authorizationUrl, "https://signicat.example/auth");
  assert.equal(digid.config.issuer, "https://signicat.example");
  assert.equal(digid.config.clientId, "nl-portal-digid");
  assert.equal(digid.config.clientSecret, "$(env:KEYCLOAK_DIGID_CLIENT_SECRET)");
  assert.equal(digid.config.validateSignature, "true");
  assert.equal(digid.config.useJwksUrl, "true");
  assert.equal(digid.config.pkceEnabled, "true");
  assert.equal(digid.config.pkceMethod, "S256");
  assert.equal(digid.config.disableUserInfo, "true");
  assert.equal(digid.config.defaultScope, "openid nin");
  assert.equal(realm(PRD, { idp: { ...IDP, digid: { ...IDP.digid, scope: "openid" } } }).identityProviders[0].config.defaultScope, "openid", "een simulator kent de scope nin niet");
  assert.equal(digid.config.forwardParameters, "acr_values");
  assert.equal(digid.config.syncMode, "FORCE");
});

test("DigiD: de ingebouwde mapper zet acr en nin (waarde .+, reguliere expressie) in sessienotities, nin_type en inlogmiddel staan vast; geen nlportal-mapper", () => {
  for (const tenant of [ACC, PRD, PRD_WALLET]) {
    const mappers = idpMappers(realm(tenant), "digid");
    assert.equal(mappers.some((m) => m.identityProviderMapper.startsWith("nlportal-")), false);
    const m = mappers.find((x) => x.identityProviderMapper === INGEBOUWD);
    assert.equal(m.config.syncMode, "FORCE");
    assert.equal(m.config["are.claim.values.regex"], "true");
    assert.deepEqual(JSON.parse(m.config.claims), [{ key: "acr", value: ".+" }, { key: "nin", value: ".+" }]);
    // Het BSN-type en het inlogmiddel komen niet uit het token maar zijn vast per koppeling (#1295).
    const vast = Object.fromEntries(mappers.filter((x) => x.identityProviderMapper === "hardcoded-user-session-attribute-idp-mapper").map((x) => [x.config.attribute, x.config["attribute.value"]]));
    assert.deepEqual(vast, { nin_type: "BSN", inlogmiddel: "digid" });
  }
});

test("de client geeft inlogmiddel en acr in het ID-token en nin en nin_type in de userinfo (nin_type toetst de BFF, #550); acting_subject_id bestaat niet meer (ADR 0035)", () => {
  const c = client(realm(PRD), "nl-portal-backend");
  const claim = (naam) => noteMappers(c).filter((m) => m.config["claim.name"] === naam);
  for (const naam of ["inlogmiddel", "acr"]) for (const m of claim(naam)) assert.deepEqual([m.config["id.token.claim"], m.config["userinfo.token.claim"]], ["true", "false"], naam);
  assert.deepEqual(claim("acting_subject_id"), []);
  for (const naam of ["nin", "nin_type"]) for (const m of claim(naam)) assert.deepEqual([m.config["id.token.claim"], m.config["userinfo.token.claim"]], ["false", "true"], naam);
  assert.deepEqual(claim("nin").map((m) => m.config["user.session.note"]).sort(), ["nin", "nin.identifier"]);
  assert.equal(claim("nin_type")[0].config["user.session.note"], "nin_type");
  assert.equal(claim("inlogmiddel")[0].config["user.session.note"], "inlogmiddel");
});

test("het minimumniveau van de tenant wordt gevalideerd; de niveaus zijn de acr-waarden van de volgordetabel van de BFF", () => {
  assert.deepEqual(Object.keys(DIGID_NIVEAU), ["basis", "midden", "substantieel", "hoog"]);
  assert.throws(() => realm({ ...ACC, minimumNiveau: "onbekend" }), /minimumNiveau/);
  assert.throws(() => realm({ ...PRD, minimumNiveau: "midden" }), /substantieel/);
  assert.doesNotThrow(() => realm({ ...PRD, minimumNiveau: undefined }));
});

test("wallet (OIDC): code-flow met clientauthenticatie, PKCE S256, gevalideerde handtekening, geen geheim in het realm", () => {
  const wallet = realm(PRD_WALLET).identityProviders.find((i) => i.alias === "yivi");
  assert.equal(wallet.providerId, "oidc");
  assert.equal(wallet.config.validateSignature, "true");
  assert.equal(wallet.config.useJwksUrl, "true");
  assert.equal(wallet.config.pkceEnabled, "true");
  assert.equal(wallet.config.pkceMethod, "S256");
  assert.match(wallet.config.clientAuthMethod, /^(client_secret_post|client_secret_basic|private_key_jwt)$/);
  assert.match(wallet.config.clientSecret, /^\$\(env:/);
  for (const sleutelnaam of ["authorizationUrl", "tokenUrl", "jwksUrl", "issuer"]) assert.match(wallet.config[sleutelnaam], /^https:/);
});

test("buiten ontwikkeling weigert de generator elke koppelings-URL zonder TLS", () => {
  const onveilig = { ...IDP, digid: { ...IDP.digid, tokenUrl: "http://signicat.example/token" } };
  assert.throws(() => realm(PRD, { idp: onveilig }), /https/);
  assert.throws(() => realm(PRD_WALLET, { idp: { ...IDP, yivi: { ...IDP.yivi, tokenUrl: "http://wallet.example/token" } } }), /https/);
});

// --- Weigeringen ---

test("de generator weigert een DigiD-koppeling zonder clientId", () => {
  for (const clientId of [undefined, "", "   "]) {
    assert.throws(() => realm(PRD, { idp: { ...IDP, digid: { ...IDP.digid, clientId } } }), /clientId/);
  }
});

test("de generator weigert ontbrekende koppelingsgegevens, een onbekend inlogmiddel en ontbrekende clientsleutels", () => {
  assert.throws(() => realm(PRD, { idp: {} }), /digid/);
  assert.throws(() => realm({ ...PRD, inlogmiddelen: ["eherkenning"] }), /eherkenning/);
  assert.throws(() => realm(PRD, { clientSleutels: [] }), /clientsleutel/i);
  assert.throws(() => realm(PRD, { clientSleutels: [{ ...sleutel.publiek, kid: undefined }] }), /kid/);
  assert.throws(() => realm(PRD, { clientSleutels: [{ ...sleutel.publiek, alg: "RS256" }] }), /PS256/);
  assert.throws(() => realm(PRD, { clientSleutels: [sleutel.publiek, sleutel.publiek] }), /kid/i);
  assert.throws(() => realm(PRD, { clientSleutels: [{ ...sleutel.publiek, d: "geheim" }] }), /priv/i);
});

test("het realm-id volgt uit de parameter en een tenant zonder domein wordt geweigerd", () => {
  assert.equal(realm(PRD, { realm: OIN }).realm, OIN);
  assert.throws(() => realm({ ...PRD, domeinen: [] }), /domein/i);
});

// --- Tussenfase (ASVS 10.4/V13): de SPA-client alleen in ontwikkeling; geen lokale login, wildcard-redirect of offline token elders ---

for (const [naam, tenant] of Object.entries(NIET_DEV)) {
  test(`${naam}: geen SPA-client, geen directe grants, geen wildcard-redirect, geen offline tokens`, () => {
    const r = realm(tenant);
    assert.equal(client(r, "nl-portal"), undefined, "er is geen SPA-client meer");
    for (const c of r.clients) {
      assert.ok(!c.directAccessGrantsEnabled, `${c.clientId}: directAccessGrantsEnabled`);
      assert.ok(!c.implicitFlowEnabled, `${c.clientId}: implicitFlowEnabled`);
      for (const uri of [...(c.redirectUris ?? []), ...(c.attributes?.["post.logout.redirect.uris"] ?? "").split("##")]) {
        assert.doesNotMatch(uri, /[*+]/, `${c.clientId}: wildcard in ${uri}`);
      }
    }
  });
}

test("in elk omgevingstype: geen offline_access op een client; offline sessies zijn begrensd tot de SSO-tijd; refresh-tokens roteren", () => {
  for (const tenant of [DEV, ...Object.values(NIET_DEV)]) {
    const r = realm(tenant);
    for (const c of r.clients) {
      for (const scope of [...(c.defaultClientScopes ?? []), ...(c.optionalClientScopes ?? [])]) assert.notEqual(scope, "offline_access", `${tenant.omgevingstype}: ${c.clientId}`);
    }
    assert.equal(r.offlineSessionMaxLifespanEnabled, true);
    assert.ok(r.offlineSessionMaxLifespan <= 8 * 60 * 60);
    assert.equal(r.revokeRefreshToken, true);
  }
});

// --- BSN niet in gebruikersnaam of tokens (ASVS 14.2.6, ADR 0022 besluit 11) ---

for (const [naam, tenant] of Object.entries(ALLE)) {
  test(`${naam}: nl-portal-backend heeft geen scope die gebruikersgegevens in het token zet (profile, email); geen refresh-token; audience`, () => {
    const c = client(realm(tenant), "nl-portal-backend");
    for (const scope of ["profile", "email", "address", "phone"]) assert.ok(!c.defaultClientScopes.includes(scope), `standaardscope ${scope}`);
    assert.equal(c.attributes["use.refresh.tokens"], "false");
    const aud = c.protocolMappers.find((m) => m.protocolMapper === "oidc-audience-mapper");
    assert.equal(aud.config["included.client.audience"], "nl-portal-backend");
    assert.equal(aud.config["access.token.claim"], "true");
  });

  test(`${naam}: de gebruikersnaam van een gebrokerde gebruiker bevat nooit een identificerend nummer (NameID, claim sub, attribuut)`, () => {
    const r = realm(tenant);
    for (const m of r.identityProviderMappers.filter((x) => /username/.test(x.identityProviderMapper))) {
      assert.doesNotMatch(m.config.template, /NAMEID|CLAIM|ATTRIBUTE/, `${m.identityProviderAlias}: ${m.config.template}`);
      assert.ok(m.config.template.includes("${UUID}"), "een willekeurige waarde als gebruikersnaam");
    }
  });
}

// --- Testinlogmiddel: demo-gebruikers alleen in ontwikkeling (review M3) ---

test("test (OTA): testinlogmiddel met de standaard browserflow maar zonder de vaste demo-gebruikers uit Git", () => {
  const r = realm(OTA);
  assert.equal(r.browserFlow, "browser");
  assert.deepEqual(r.users ?? [], []);
});

// --- Generator weigert (review M2, L2, L3; security L3, L5) ---



test("de generator weigert sessietijden van nul, negatieve of een inactiviteit boven de absolute duur", () => {
  assert.throws(() => realm({ ...ACC, sessie: { inactiviteit: "PT0S" } }), /sessie/i);
  assert.throws(() => realm({ ...ACC, sessie: { absoluut: "PT0S" } }), /sessie/i);
  assert.throws(() => realm({ ...ACC, sessie: { inactiviteit: "PT10M", absoluut: "PT5M" } }), /sessie/i);
});

test("de generator weigert een onbekend minimumniveau en, in productie, een niveau onder substantieel", () => {
  assert.throws(() => realm({ ...ACC, minimumNiveau: "laag" }), /minimumNiveau/);
  for (const spook of ["toString", "constructor", "__proto__", 7]) assert.throws(() => realm({ ...ACC, minimumNiveau: spook }), /minimumNiveau/, String(spook));
  assert.throws(() => realm({ ...PRD, minimumNiveau: "basis" }), /substantieel/);
  assert.throws(() => realm({ ...PRD, minimumNiveau: "midden" }), /substantieel/);
  assert.doesNotThrow(() => realm({ ...PRD, minimumNiveau: "substantieel" }));
});

test("de generator weigert kcc-substitutie en onbruikbare waarden in tenant- of koppelingsgegevens", () => {
  assert.throws(() => realm({ ...ACC, naam: "$(env:KEYCLOAK_YIVI_CLIENT_SECRET)" }), /kcc-substitutie/);
  assert.throws(() => realm({ ...ACC, naam: "$(file:UTF-8:/pad)" }), /kcc-substitutie/);
  assert.throws(() => realm(ACC, { idp: { ...IDP, digid: { ...IDP.digid, idpEntityId: "https://x.example/$(env:A)" } } }), /kcc-substitutie/);
  for (const domein of ["evil.example/x", "a@b.example", "mijn.example:8443", "", "UPPER CASE", "https://mijn.example"]) {
    assert.throws(() => realm({ ...ACC, domeinen: [domein] }), /domein/i, domein);
  }
});

test("buiten ontwikkeling moet de broker-URL https zijn", () => {
  assert.throws(() => realm(PRD, { brokerUrl: "http://login.example" }), /https/);
  assert.doesNotThrow(() => realm(PRD, { brokerUrl: "https://login.example" }));
});

// --- Overig uit de securitytoets (L2, L7, L8) ---

for (const [naam, tenant] of Object.entries(ALLE)) {
  test(`${naam}: brute-force-detectie staat expliciet in het realm en gebruikersevents worden niet opgeslagen (BSN en IP-adres, ASVS 16.2.5/14.2.6; filter volgt in #191)`, () => {
    const r = realm(tenant);
    assert.equal(r.bruteForceProtected, true);
    assert.equal(r.permanentLockout, false);
    assert.ok(r.failureFactor <= 10 && r.failureFactor >= 3, "aantal pogingen vóór blokkade");
    assert.ok(r.waitIncrementSeconds >= 60);
    assert.ok(r.maxFailureWaitSeconds >= r.waitIncrementSeconds);
    assert.ok(r.maxDeltaTimeSeconds >= 3600);
    assert.equal(r.eventsEnabled, false, "gebruikersevents bevatten bij een DigiD-login de NameID (BSN) en het IP-adres");
    assert.deepEqual(r.eventsListeners, [], "ook geen logregel per event (error-events bevatten dezelfde details)");
    assert.equal(r.adminEventsEnabled, true);
    assert.equal(r.adminEventsDetailsEnabled, false, "admin-events zonder representaties (die kunnen een federated identity met BSN bevatten)");
  });
}

test("de wallet-koppeling gebruikt de ingebouwde mapper: acr en nin (waarde .+, reguliere expressie), vaste nin_type en inlogmiddel, en geen mapper voor legal_subject_id", () => {
  const mappers = idpMappers(realm(PRD_WALLET), "yivi");
  const m = mappers.find((x) => x.identityProviderMapper === INGEBOUWD);
  assert.equal(m.config.syncMode, "FORCE");
  assert.equal(m.config["are.claim.values.regex"], "true");
  assert.deepEqual(JSON.parse(m.config.claims), [{ key: "acr", value: ".+" }, { key: "nin", value: ".+" }]);
  const vast = Object.fromEntries(mappers.filter((x) => x.identityProviderMapper === "hardcoded-user-session-attribute-idp-mapper").map((x) => [x.config.attribute, x.config["attribute.value"]]));
  assert.deepEqual(vast, { nin_type: "BSN", inlogmiddel: "yivi" });
  assert.equal(mappers.some((x) => x.identityProviderMapper.startsWith("nlportal-")), false);
  assert.equal(mappers.flatMap(gezetteNotities).includes("legal_subject_id"), false);
});

test("het OIN is precies twintig cijfers (het gaat in redirect-URI's en de back-channel-URL)", () => {
  for (const oin of ["123", "0000009900000000000a", "00000099000000000001/../x", "$(env:A)", "000000990000000000011", undefined]) assert.throws(() => realm({ ...ACC, oin }), /OIN/, String(oin));
  assert.doesNotThrow(() => realm(ACC));
});

test("Yivi via Ver.iD (OIDC, alleen ontwikkeling): vaste Ver.iD-adressen, PKCE S256, gevalideerde handtekening, scope nin, geen geheim in het realm", () => {
  const verid = realm(DEV_VERID).identityProviders.find((i) => i.alias === "yivi");
  assert.equal(verid.providerId, "oidc");
  assert.equal(verid.config.authorizationUrl, "https://ssi.oauth.ver.id/authorization/oauth/request");
  assert.equal(verid.config.tokenUrl, "https://ssi.oauth.ver.id/token/grant");
  assert.equal(verid.config.jwksUrl, "https://ssi.oauth.ver.id/jwks.json");
  assert.equal(verid.config.issuer, "https://ssi.oauth.ver.id/");
  assert.equal(verid.config.defaultScope, "openid nin");
  assert.equal(verid.config.validateSignature, "true");
  assert.equal(verid.config.useJwksUrl, "true");
  assert.equal(verid.config.pkceEnabled, "true");
  assert.equal(verid.config.pkceMethod, "S256");
  assert.equal(verid.config.clientAuthMethod, "client_secret_post");
  assert.equal(verid.config.disableUserInfo, "true");
  assert.equal(verid.config.clientId, "$(env:KEYCLOAK_VERID_CLIENT_ID)");
  assert.equal(verid.config.clientSecret, "$(env:KEYCLOAK_VERID_CLIENT_SECRET)");
});

test("Yivi via Ver.iD: het BSN komt uit nin.identifier in de sessienotitie acting_subject_id en het niveau staat vast op laag (vertegenwoordiging: zie de test hieronder)", () => {
  const mappers = idpMappers(realm(DEV_VERID), "yivi");
  const acting = mappers.find((m) => m.identityProviderMapper === INGEBOUWD);
  assert.equal(acting.config["are.claim.values.regex"], "true");
  assert.deepEqual(JSON.parse(acting.config.claims), [{ key: "nin.identifier", value: ".+" }]);
  // De ingebouwde mapper noemt de notitie naar de claim; de client leest nin.identifier en geeft hem uit als claim nin.
  const lees = noteMappers(client(realm(DEV_VERID), "nl-portal-backend")).filter((m) => m.config["user.session.note"] === "nin.identifier");
  assert.deepEqual(lees.map((m) => m.config["claim.name"]), ["nin"]);
  const acr = mappers.find((m) => m.config.attribute === "acr");
  assert.equal(acr.config.attribute, "acr");
  assert.equal(acr.config["attribute.value"], "basis");
});

test("Yivi via Ver.iD is alleen toegestaan in ontwikkeling: elders weigert de generator het realm", () => {
  for (const [naam, tenant] of Object.entries({ acceptatie: ACC, test: OTA, productie: PRD })) {
    assert.throws(() => realm({ ...tenant, inlogmiddelen: ["yivi"] }, { idp: IDP_VERID }), /Ver.iD.*ontwikkeling/, naam);
  }
});

test("zonder broker verid gebruikt yivi het generieke fragment met de koppelingsgegevens van de tenant", () => {
  const yivi = realm(PRD_WALLET).identityProviders.find((i) => i.alias === "yivi");
  assert.equal(yivi.config.clientId, "nl-portal");
  assert.equal(yivi.config.authorizationUrl, "https://wallet.example/auth");
});

test("Yivi via Ver.iD zet geen sessienotitie legal_subject_id: een lege notitie geeft een lege claim en de BFF weigert die als vertegenwoordiging", () => {
  const mappers = idpMappers(realm(DEV_VERID), "yivi");
  assert.equal(mappers.some((m) => gezetteNotities(m).includes("legal_subject_id") || m.config["claim.name"]?.includes("legal_subject_id")), false);
  assert.ok(mappers.some((m) => gezetteNotities(m).includes("nin.identifier")), "het BSN-pad blijft staan");
});

// --- T24 (#523): back-channel logout en SSO-tijden ---

const kotlin = (pad) => readFileSync(join(REPO, pad), "utf8");

for (const [naam, tenant] of [["dev", DEV], ["acceptatie", ACC], ["productie", PRD]]) {
  test(`${naam}: nl-portal-backend heeft een back-channel-logout-URL via de host van de tenant, met sid`, () => {
    const c = client(realm(tenant), "nl-portal-backend");
    // Ontwikkeling: Keycloak bereikt de frontend via het compose-netwerk (netwerkalias = tenantdomein, interne poort 8081); :3000 is alleen de host-poort voor de browser.
    const origin = tenant.omgevingstype === "ontwikkeling" ? `http://${tenant.domeinen[0]}:8081` : `https://${tenant.domeinen[0]}`;
    assert.equal(c.attributes["backchannel.logout.url"], `${origin}${BACKCHANNEL_LOGOUT_PAD}`);
    assert.equal(c.attributes["backchannel.logout.session.required"], "true", "het logout-token draagt de sid, waarop het sessieregister van de backend is gebouwd");
    assert.equal(c.attributes["backchannel.logout.revoke.offline.tokens"], "false");
    assert.equal(c.frontchannelLogout, false);
  });
}

test("het back-channel-logoutpad van het realm is dat van de backend (BffNamen.BACKCHANNEL_LOGOUT)", () => {
  const pad = /const val BACKCHANNEL_LOGOUT = "([^"]+)"/.exec(kotlin("backend/bff-authentication/src/main/kotlin/nl/nlportal/bff/BffNamen.kt"))?.[1];
  assert.equal(pad, BACKCHANNEL_LOGOUT_PAD);
});

test("het ID-tokenalgoritme van het realm en de client is dat van de backend (BffNamen.ID_TOKEN_ALGORITME)", () => {
  // De backend accepteert alleen dit algoritme (idTokenDecoderFactory en het logout-token); wijkt het realm of de client af, dan faalt elke login.
  const algoritme = /val ID_TOKEN_ALGORITME: SignatureAlgorithm = SignatureAlgorithm[.]([A-Z0-9]+)/.exec(kotlin("backend/bff-authentication/src/main/kotlin/nl/nlportal/bff/BffNamen.kt"))?.[1];
  assert.ok(algoritme, "BffNamen.ID_TOKEN_ALGORITME is niet gevonden");
  for (const tenant of Object.values(ALLE)) {
    const r = realm(tenant);
    assert.equal(r.defaultSignatureAlgorithm, algoritme, "het realm ondertekent met een ander algoritme dan de backend verwacht");
    assert.equal(client(r, "nl-portal-backend").attributes["id.token.signed.response.alg"], algoritme, "de client vraagt een ander ID-tokenalgoritme dan de backend verwacht");
  }
});

test("de SSO-tijden van het realm zijn nooit langer dan de portaaltijden van de tenant", () => {
  // De portaaltijden en hun grenzen staan in de backend (Sessie in TenantModel.kt); het realm mag niet langer leven dan het portaal,
  // anders zou een verlopen portaalsessie stil worden hersteld door de nog levende SSO-sessie van Keycloak.
  const model = kotlin("backend/core/src/main/kotlin/nl/nlportal/core/tenancy/TenantModel.kt");
  const maxInactiviteit = Number(/MAX_INACTIVITEIT: Duration = Duration\.ofMinutes\((\d+)\)/.exec(model)?.[1]) * 60;
  const maxAbsoluut = Number(/MAX_ABSOLUUT: Duration = Duration\.ofHours\((\d+)\)/.exec(model)?.[1]) * 3600;
  assert.ok(maxInactiviteit > 0 && maxAbsoluut > 0, "de grenzen van de backend zijn niet te lezen");
  const tenants = [...DEMO_TENANTS, ACC, { ...ACC, sessie: { inactiviteit: "PT10M", absoluut: "PT2H" } }, { ...ACC, sessie: { inactiviteit: "PT1M", absoluut: "PT30M" } }];
  for (const tenant of tenants) {
    const r = realm(tenant);
    const sessie = tenant.sessie ?? {};
    const portaalInactiviteit = sessie.inactiviteit ? duurInSeconden(sessie.inactiviteit) : maxInactiviteit;
    const portaalAbsoluut = sessie.absoluut ? duurInSeconden(sessie.absoluut) : maxAbsoluut;
    assert.ok(r.ssoSessionIdleTimeout <= portaalInactiviteit, `SSO Session Idle ${r.ssoSessionIdleTimeout} > portaal ${portaalInactiviteit}`);
    assert.ok(r.ssoSessionMaxLifespan <= portaalAbsoluut, `SSO Session Max ${r.ssoSessionMaxLifespan} > portaal ${portaalAbsoluut}`);
    assert.ok(r.ssoSessionIdleTimeout <= maxInactiviteit && r.ssoSessionMaxLifespan <= maxAbsoluut);
    assert.equal(r.rememberMe, false, "geen remember-me: dat verlengt de SSO-sessie voorbij het portaal");
    assert.equal(r.offlineSessionMaxLifespan <= maxAbsoluut, true, "ook een offline sessie leeft niet langer dan het portaal");
  }
});

// Open Formulieren (#495)
const OF = { domeinen: ["formulieren.hetwijdeveld.example"] };

test("zonder openFormulieren krijgt het realm geen client open-formulieren", () => {
  assert.equal(client(realm(ACC), "open-formulieren"), undefined);
});

test("open-formulieren: vertrouwelijk, code flow met PKCE S256, geen directe grants, back-channel-logout met sessie en exacte URI's per tenantdomein", () => {
  const c = client(realm(ACC, { openFormulieren: OF }), "open-formulieren");
  assert.equal(c.publicClient, false);
  assert.equal(c.clientAuthenticatorType, "client-secret");
  assert.equal(c.secret, "$(env:KEYCLOAK_OPEN_FORMULIEREN_CLIENT_SECRET)", "het geheim komt uit het secret-beheer via kcc-substitutie");
  assert.equal(c.standardFlowEnabled, true);
  assert.equal(c.implicitFlowEnabled, false);
  assert.equal(c.directAccessGrantsEnabled, false);
  assert.equal(c.serviceAccountsEnabled, false);
  assert.equal(c.attributes["pkce.code.challenge.method"], "S256");
  assert.equal(c.attributes["backchannel.logout.url"], "https://formulieren.hetwijdeveld.example/auth/oidc/backchannel-logout/");
  assert.equal(c.attributes["backchannel.logout.session.required"], "true");
  assert.deepEqual(c.redirectUris, ["https://formulieren.hetwijdeveld.example/auth/oidc/callback", "https://formulieren.hetwijdeveld.example/auth/oidc/callback/"]);
  assert.equal(c.attributes["post.logout.redirect.uris"], "https://formulieren.hetwijdeveld.example/");
  assert.ok(c.redirectUris.every((u) => !u.includes("*")));
  assert.equal(c.defaultClientScopes.join(), "basic", "geen profile of email");
});

test("open-formulieren in ontwikkeling gebruikt http op de ontwikkelpoort; meerdere domeinen geven meer redirect-URI's", () => {
  const c = client(realm(DEMO_TENANTS[0], { openFormulieren: { domeinen: ["of.localhost", "of2.localhost"] } }), "open-formulieren");
  assert.equal(c.redirectUris.length, 4);
  assert.ok(c.redirectUris.every((u) => u.startsWith("http://of")));
  assert.equal(c.attributes["post.logout.redirect.uris"], "http://of.localhost:8000/##http://of2.localhost:8000/");
});

test("open-formulieren deelt dezelfde vaste IdP-aliassen en realmbrede SSO-tijd; geen IdP-hint-beperking op de client", () => {
  const r = realm(ACC, { openFormulieren: OF });
  assert.deepEqual(r.identityProviders.map((i) => i.alias).sort(), ["digid", "yivi"]);
  assert.ok(r.ssoSessionIdleTimeout <= 900);
  assert.equal(client(r, "open-formulieren").attributes["kc.idp.hint"], undefined);
});

test("de generator weigert ongeldige of lege domeinen van Open Formulieren en kcc-substitutie daarin", () => {
  assert.throws(() => realm(ACC, { openFormulieren: { domeinen: [] } }), /minstens één domein/);
  assert.throws(() => realm(ACC, { openFormulieren: { domeinen: ["Hoofd.Example"] } }), /Ongeldig domein/);
  assert.throws(() => realm(ACC, { openFormulieren: { domeinen: ["a.example"], x: "$(env:GEHEIM)" } }), /\$\(/);
});
