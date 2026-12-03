// De echte login van de BFF (#506, slice 1): de backend (`:app:bootRun`) tegen het echte Keycloak van de dev-compose (eigen image,
// realm uit keycloak/realm-template), gedreven als een browser. Bewijst wat de testprovider van de ITs niet kan: dat Keycloak het
// authorization-request van de BFF aanneemt (PS256 `private_key_jwt`, PKCE, `prompt=login`), de callback `iss` meestuurt, het
// ID-token `acr`, `inlogmiddel` en `auth_time` en de userinfo `acting_subject_id` bevat die `Inlogbeslisser` accepteert, de sessiecookie
// werkt en uitloggen de sessie bij Keycloak beëindigt.
//
// Draaien: `mise run keycloak:bff-login-test` (zet de stack zelf op en ruimt hem op). Los tegen een draaiende stack: zie de
// omgevingsvariabelen hieronder.
import { before, describe, it } from "node:test";
import assert from "node:assert/strict";
import { decodeJwt, metaRefresh } from "./browser.mjs";
import { BSN, GEBRUIKER, KEYCLOAK, OIN, PUBLIEK, REALM, WACHTWOORD, browser, loginViaSimulator, startLogin, vulInlogformulierIn, zetDemoWachtwoord } from "./bff-helpers.mjs";

describe("echte login van de BFF tegen Keycloak", () => {
  before(zetDemoWachtwoord);

  it("zonder sessie meldt het sessie-endpoint dat er niet is ingelogd en welke middelen aan staan", async () => {
    const b = browser();
    const r = await b.verzoek(`${PUBLIEK}/api/public/sessie`);
    assert.equal(r.status, 200);
    const sessie = JSON.parse(r.tekst);
    // Naast het testinlogmiddel staat digid aan: lokaal is dat de DigiD-simulator (#492).
    assert.deepEqual({ ...sessie, inlogmiddelen: [...sessie.inlogmiddelen].sort() }, { ingelogd: false, loginPad: `/oauth2/authorization/${OIN}`, inlogmiddelen: ["digid", "gebruikersnaam"] });
  });

  it("logt in met een PS256-clientassertion, PKCE en een vers wachtwoord, en uit bij Keycloak", async () => {
    const b = browser();
    const { start, authUrl, pagina } = await startLogin(b);

    // Het authorization-request: PKCE, state, nonce en `prompt=login` zodat Keycloak niet stil een bestaande sessie teruggeeft.
    const q = authUrl.searchParams;
    assert.equal(authUrl.origin + authUrl.pathname, `${KEYCLOAK}/realms/${REALM}/protocol/openid-connect/auth`);
    assert.equal(q.get("response_type"), "code");
    assert.equal(q.get("client_id"), "nl-portal-backend");
    assert.equal(q.get("code_challenge_method"), "S256");
    assert.ok(q.get("code_challenge"), "PKCE-challenge ontbreekt");
    assert.ok(q.get("state") && q.get("nonce"), "state en nonce ontbreken");
    assert.equal(q.get("prompt"), "login");
    assert.equal(q.get("redirect_uri"), `${PUBLIEK}/login/oauth2/code/${OIN}`);
    assert.equal(q.get("client_secret"), null, "nooit een client_secret");
    const flow = b.cookie(new URL(PUBLIEK).hostname, "__Host-nlp-flow");
    assert.ok(flow, "flowcookie ontbreekt");
    assert.match(flow.raw, /HttpOnly/i);
    assert.match(flow.raw, /SameSite=Lax/i);

    // Inloggen bij Keycloak; de callback komt met `iss` (RFC 9207) en een code terug.
    const na = await vulInlogformulierIn(b, pagina);
    assert.equal(na.status, 302, `Keycloak stuurt naar de callback: ${na.tekst.slice(0, 300)}`);
    const callback = new URL(na.headers.location);
    assert.equal(callback.origin + callback.pathname, `${PUBLIEK}/login/oauth2/code/${OIN}`);
    assert.equal(callback.searchParams.get("iss"), `${KEYCLOAK}/realms/${REALM}`);
    assert.equal(callback.searchParams.get("state"), q.get("state"));
    assert.ok(callback.searchParams.get("code"));

    // De callback: de BFF wisselt de code in (private_key_jwt) en laat `Inlogbeslisser` het ID-token toetsen. Een weigering is een 302 naar `/?inloggen=mislukt`.
    const terug = await b.verzoek(callback.toString());
    assert.equal(terug.status, 200, `de callback is geweigerd (${terug.headers.location ?? ""}): zie het log van de backend`);
    const doel = metaRefresh(terug.tekst);
    assert.equal(doel, "/", "de tussenpagina verwijst naar het returnTo-pad");
    const sessie = b.cookie(new URL(PUBLIEK).hostname, "__Host-Http-NLP");
    assert.ok(sessie, "sessiecookie ontbreekt");
    assert.match(sessie.raw, /HttpOnly/i);
    assert.match(sessie.raw, /SameSite=Strict/i);
    assert.match(sessie.raw, /Secure/i);
    assert.ok(sessie.waarde.length >= 43, "sessie-ID te kort");
    assert.equal(b.cookie(new URL(PUBLIEK).hostname, "__Host-nlp-flow"), undefined, "flowcookie is na de callback weg");

    // Ingelogd: afgeleide identiteit, nooit een token of BSN.
    const status = await b.verzoek(`${PUBLIEK}/api/public/sessie`);
    assert.equal(status.status, 200);
    const body = JSON.parse(status.tekst);
    assert.equal(body.ingelogd, true);
    assert.equal(body.vertegenwoordigde, "burger");
    assert.equal(body.inlogmiddel, "gebruikersnaam");
    assert.equal(body.namensEenAnder, false);
    assert.ok(Date.parse(body.verlooptOp) > Date.now(), "verlooptOp ligt in de toekomst");
    assert.ok(body.inactiviteitSeconden > 0);
    assert.ok(!status.tekst.includes(BSN) && !/eyJ[A-Za-z0-9_-]{10,}/.test(status.tekst), "geen BSN of token in de sessiestatus");

    // Uitloggen: POST met CSRF-token en Origin, daarna RP-initiated logout bij Keycloak.
    const csrf = b.cookie(new URL(PUBLIEK).hostname, "__Host-XSRF-TOKEN");
    assert.ok(csrf, "CSRF-cookie ontbreekt");
    const uit = await b.verzoek(`${PUBLIEK}/logout`, { method: "POST", headers: { origin: PUBLIEK, "x-xsrf-token": csrf.waarde } });
    assert.equal(uit.status, 302);
    const eind = new URL(uit.headers.location);
    assert.equal(eind.origin + eind.pathname, `${KEYCLOAK}/realms/${REALM}/protocol/openid-connect/logout`);
    const hint = eind.searchParams.get("id_token_hint");
    assert.ok(hint, "id_token_hint ontbreekt");
    const claims = decodeJwt(hint);
    assert.equal(claims.iss, `${KEYCLOAK}/realms/${REALM}`);
    assert.equal(claims.acr, "Basis");
    assert.equal(claims.inlogmiddel, "gebruikersnaam");
    assert.equal(claims.acting_subject_id, undefined, "het BSN staat niet in het ID-token: id_token_hint gaat de browser in");
    assert.ok(!eind.toString().includes(BSN), "geen BSN in de logout-redirect");
    // Het ID-token blijft in de Redis-sessie en gaat als `id_token_hint` de browser in: geen identificerende claims. `nl-portal-backend` heeft alleen
    // de clientscope `basic` (sub, auth_time), niet `profile`, `email` of `roles`; `sub` is het Keycloak-gebruikers-ID, niet de NameID of het BSN.
    for (const naam of ["preferred_username", "name", "given_name", "family_name", "email", "email_verified", "realm_access", "resource_access"]) {
      assert.equal(claims[naam], undefined, `het ID-token bevat de identificerende claim ${naam}`);
    }
    assert.match(claims.sub, /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/, "sub is het Keycloak-gebruikers-ID (UUID), niet de NameID");
    const payload = JSON.stringify(claims);
    assert.ok(!payload.includes(BSN) && !payload.includes("s00000000:"), "geen BSN of NameID-sectorprefix in het ID-token");
    assert.ok(claims.auth_time, "auth_time ontbreekt");
    assert.equal(eind.searchParams.get("post_logout_redirect_uri"), `${PUBLIEK}/`);
    const klaar = await b.volg(eind.toString(), {}, { stop: (u) => u.startsWith(PUBLIEK) });
    assert.ok(klaar.gestopt?.startsWith(`${PUBLIEK}/`) || klaar.status === 200, "Keycloak rondt het uitloggen af");

    // Bij Keycloak is de sessie weg: een stil authorization-request (prompt=none) vraagt opnieuw om inloggen.
    const stil = new URL(authUrl);
    stil.searchParams.set("prompt", "none");
    stil.searchParams.set("state", "x");
    const antwoord = await b.verzoek(stil.toString());
    assert.equal(antwoord.status, 302);
    assert.equal(new URL(antwoord.headers.location).searchParams.get("error"), "login_required");

    // En de portaalsessie is weg.
    const daarna = await b.verzoek(`${PUBLIEK}/api/public/sessie`);
    assert.equal(JSON.parse(daarna.tekst).ingelogd, false);
  });

  it("weigert een verkeerd wachtwoord zonder sessie", async () => {
    const b = browser();
    const { pagina } = await startLogin(b);
    const na = await vulInlogformulierIn(b, pagina, "fout-wachtwoord");
    assert.equal(na.status, 200, "Keycloak toont het formulier opnieuw");
    const status = await b.verzoek(`${PUBLIEK}/api/public/sessie`);
    assert.equal(JSON.parse(status.tekst).ingelogd, false);
  });
});

// De DigiD-kaart lokaal (#492): kaart -> kc_idp_hint=digid -> koppeling digid -> DigiD-simulator (realm digid-sim) -> ondertekende SAML-assertion ->
// sessie met BSN. De BFF toetst het niveau (acr) en het BSN (NameID-vorm `s00000000:<bsn>`, elfproef) zoals bij echte DigiD.
describe("login met de DigiD-kaart via de lokale DigiD-simulator", () => {
  it("de koppeling accepteert de ondertekende assertion van de simulator en stuurt met een code naar de callback van de BFF", async () => {
    for (const gebruiker of ["merel", "ongeldig"]) {
      const { authUrl, callback } = await loginViaSimulator(browser(), gebruiker);
      assert.equal(authUrl.searchParams.get("kc_idp_hint"), "digid", "de kaart zet de hint voor de koppeling");
      assert.equal(callback.origin + callback.pathname, `${PUBLIEK}/login/oauth2/code/${OIN}`);
      assert.ok(callback.searchParams.get("code"), `${gebruiker}: Keycloak levert een code (de assertion is geldig getekend en gemapt)`);
      assert.equal(callback.searchParams.get("iss"), `${KEYCLOAK}/realms/${REALM}`);
    }
  });

  it("merel: de BFF zet een sessie met inlogmiddel digid; het BSN staat nergens in het ID-token of de sessiestatus", { todo: "Open: Keycloak zet voor een gewone burger legal_subject_id als lege tekst in de userinfo (SessionNoteMapper schrijft expliciet een lege notitie) en Inlogbeslisser weigert een lege claim als vertegenwoordiging (reden VERTEGENWOORDIGING). Zie de oplevering van #492." }, async () => {
    const b = browser();
    const { authUrl, callback } = await loginViaSimulator(b, "merel");
    assert.equal(authUrl.searchParams.get("kc_idp_hint"), "digid", "de kaart zet de hint voor de koppeling");
    assert.equal(callback.origin + callback.pathname, `${PUBLIEK}/login/oauth2/code/${OIN}`);
    const klaar = await b.verzoek(callback.toString());
    assert.equal(klaar.status, 200, `de callback is geweigerd (${klaar.headers.location ?? ""}): zie het log van de backend`);

    const status = await b.verzoek(`${PUBLIEK}/api/public/sessie`);
    const body = JSON.parse(status.tekst);
    assert.equal(body.ingelogd, true);
    assert.equal(body.inlogmiddel, "digid");
    assert.equal(body.vertegenwoordigde, "burger");
    assert.ok(!status.tekst.includes(BSN) && !status.tekst.includes("s00000000"), "geen BSN in de sessiestatus");

    // Uitloggen geeft het ID-token als hint: het draagt inlogmiddel en niveau van de simulator, nooit het BSN.
    const csrf = b.cookie(new URL(PUBLIEK).hostname, "__Host-XSRF-TOKEN");
    const uit = await b.verzoek(`${PUBLIEK}/logout`, { method: "POST", headers: { origin: PUBLIEK, "x-xsrf-token": csrf.waarde } });
    assert.equal(uit.status, 302);
    const claims = decodeJwt(new URL(uit.headers.location).searchParams.get("id_token_hint"));
    assert.equal(claims.inlogmiddel, "digid");
    assert.equal(claims.acr, "urn:oasis:names:tc:SAML:2.0:ac:classes:PasswordProtectedTransport", "minimumniveau basis van de demo-tenant");
    assert.equal(claims.acting_subject_id, undefined);
    assert.ok(!JSON.stringify(claims).includes(BSN) && !JSON.stringify(claims).includes("s00000000"), "geen BSN of NameID in het ID-token");
  });

  it("ongeldig: een BSN zonder geldige elfproef wordt door de BFF geweigerd en geeft geen sessie", { todo: "Open: Keycloak zet voor een gewone burger legal_subject_id als lege tekst in de userinfo (SessionNoteMapper schrijft expliciet een lege notitie) en Inlogbeslisser weigert een lege claim als vertegenwoordiging (reden VERTEGENWOORDIGING). Zie de oplevering van #492." }, async () => {
    const b = browser();
    const { callback } = await loginViaSimulator(b, "ongeldig");
    const klaar = await b.verzoek(callback.toString());
    // Een weigering is een redirect naar `/?inloggen=mislukt` (zie het eerste scenario); er is geen sessie.
    assert.equal(klaar.status, 302, "de callback weigert");
    assert.match(klaar.headers.location, /inloggen=mislukt/);
    const status = await b.verzoek(`${PUBLIEK}/api/public/sessie`);
    assert.equal(JSON.parse(status.tekst).ingelogd, false);
  });
});
