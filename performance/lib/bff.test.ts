import { test } from "node:test";
import assert from "node:assert/strict";
import {
  bewaarCookies,
  cookieHeader,
  naarBackend,
  parseLoginFormulier,
  pauzeSecondenNaLogin,
  sessieHeaders,
  startUrl,
  urlencoded,
  XSRF_COOKIE,
} from "./bff.ts";

const KEYCLOAK_PAGINA = `<html><body>
<form id="kc-form-login" onsubmit="login.disabled = true; return true;" action="http://localhost:8082/realms/nlportal/login-actions/authenticate?session_code=abc&amp;execution=e1&amp;tab_id=t1" method="post">
  <input tabindex="2" id="username" name="username" value="" type="text" autofocus autocomplete="username" />
  <input tabindex="3" id="password" name="password" type="password" autocomplete="current-password" />
  <input type="hidden" id="id-hidden-input" name="credentialId" value="" />
  <input name='csrf' type='hidden' value='a&amp;b' />
</form></body></html>`;

test("startUrl noemt de tenant en het inlogmiddel, en keert terug naar /", () => {
  assert.equal(
    startUrl("http://localhost:8080", "00000099000000000001"),
    "http://localhost:8080/oauth2/authorization/00000099000000000001?inlogmiddel=gebruikersnaam&returnTo=%2F",
  );
});

test("parseLoginFormulier leest de action (met &amp; omgezet) en alleen de hidden velden", () => {
  const formulier = parseLoginFormulier(KEYCLOAK_PAGINA);

  assert.equal(
    formulier?.action,
    "http://localhost:8082/realms/nlportal/login-actions/authenticate?session_code=abc&execution=e1&tab_id=t1",
  );
  assert.deepEqual(formulier?.velden, { credentialId: "", csrf: "a&b" });
});

test("parseLoginFormulier geeft null zonder formulier of zonder action", () => {
  assert.equal(parseLoginFormulier("<html>Inloggen mislukt</html>"), null);
  assert.equal(parseLoginFormulier("<form><input name='x' type='hidden'></form>"), null);
});

test("urlencoded codeert namen en waarden zoals een browser", () => {
  assert.equal(urlencoded({ username: "burger-001", password: "a b&c" }), "username=burger-001&password=a%20b%26c");
});

test("naarBackend zet de publieke tenanthost om en laat andere adressen ongemoeid", () => {
  const origin = "http://debosrand.localhost:3000";
  assert.equal(
    naarBackend(`${origin}/login/oauth2/code/00000099000000000001?code=1&state=2`, origin, "http://localhost:8080"),
    "http://localhost:8080/login/oauth2/code/00000099000000000001?code=1&state=2",
  );
  assert.equal(naarBackend("http://localhost:8082/realms/x", origin, "http://localhost:8080"), "http://localhost:8082/realms/x");
});

test("bewaarCookies neemt de laatste waarde en verwijdert een lege (verlopen) cookie", () => {
  const pot = { oud: "1", weg: "2" };
  bewaarCookies(pot, { oud: [{ value: "x" }, { value: "nieuw" }], weg: [{ value: "" }], extra: [{ value: "e" }] });

  assert.deepEqual(pot, { oud: "nieuw", extra: "e" });
  assert.equal(cookieHeader(pot), "oud=nieuw; extra=e");
});

test("sessieHeaders sturen cookie, CSRF-header (gelijk aan het cookie), Origin en Host mee", () => {
  const headers = sessieHeaders({ cookies: { "__Host-Http-NLP": "sessie", [XSRF_COOKIE]: "xsrf" } }, "debosrand.localhost:3000");

  assert.equal(headers.Host, "debosrand.localhost:3000");
  assert.equal(headers.Origin, "http://debosrand.localhost:3000");
  assert.equal(headers["X-XSRF-TOKEN"], "xsrf");
  assert.equal(headers.Cookie, `__Host-Http-NLP=sessie; ${XSRF_COOKIE}=xsrf`);
});

test("sessieHeaders laten de CSRF-header weg als het cookie er niet is", () => {
  assert.equal("X-XSRF-TOKEN" in sessieHeaders({ cookies: { a: "b" } }, "h:1"), false);
});

test("pauzeSecondenNaLogin blijft onder de limiet van 30 starts per minuut bij grote poelen", () => {
  assert.equal(pauzeSecondenNaLogin(10), 0);
  assert.equal(pauzeSecondenNaLogin(25), 0);
  assert.equal(pauzeSecondenNaLogin(100), 2.4);
});
