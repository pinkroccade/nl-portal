// Seam: de opdrachtregel van de realm-baseline (#489): exitcode en melding bij een fixture die invarianten schendt.
import assert from "node:assert/strict";
import { dirname, join } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { draai } from "./check-realm-baseline.mjs";

const SCRIPTS = dirname(fileURLToPath(import.meta.url));
const FIXTURE = join(SCRIPTS, "lib", "realm-baseline-fixtures", "schendend-realm.json");
const vang = () => {
  const regels = { uit: [], fout: [] };
  return { regels, uit: (t) => regels.uit.push(t), fout: (t) => regels.fout.push(t) };
};

test("de repo-realmconfig (template-profielen en demo-tenants) voldoet", async () => {
  const v = vang();
  assert.equal(await draai([], v), 0, v.regels.fout.join("\n"));
  assert.match(v.regels.uit.join(""), /voldoen/);
});

test("een realm die elke invariant schendt faalt met exitcode 1 en noemt de schendingen", async () => {
  const v = vang();
  const code = await draai(["--realm-bestand", FIXTURE, "--omgevingstype", "productie", "--inlogmiddelen", "digid,gebruikersnaam"], v);
  assert.equal(code, 1);
  const tekst = v.regels.fout.join("\n");
  for (const m of [/registrationAllowed/, /client nl-portal-backend: directAccessGrantsEnabled/, /client admin-cli: directAccessGrantsEnabled/, /directGrantFlow/, /perf/, /ssoSessionIdleTimeout/, /wachtwoordauthenticator|niet in het realm/, /onbekend/, /beheerder/, /gebruikersnaam staat/]) assert.match(tekst, m);
});

test("een live-controle zonder token of met onbekende argumenten is een gebruiksfout (exitcode 2)", async () => {
  assert.equal(await draai(["--url", "https://kc.example", "--realm", "x", "--tenants", "."], { ...vang(), env: {} }), 2);
  assert.equal(await draai(["--onzin"], vang()), 2);
});

test("een live-controle toetst het realm uit de admin-API tegen de tenantconfig", async () => {
  const v = vang();
  const haal = async (url) => {
    const antwoord = new URL(url).pathname.endsWith("/admin/realms/nlportal") ? { registrationAllowed: true, ssoSessionIdleTimeout: 900 } : [];
    return { ok: true, status: 200, json: async () => antwoord };
  };
  const tenants = join(SCRIPTS, "..", "docker-compose", "imports", "tenants");
  const code = await draai(["--url", "https://kc.example", "--realm", "nlportal", "--tenants", tenants], { ...v, env: { KEYCLOAK_ADMIN_TOKEN: "t" }, haal });
  assert.equal(code, 1);
  assert.match(v.regels.fout.join("\n"), /registrationAllowed/);
});
