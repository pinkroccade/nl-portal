import assert from "node:assert/strict";
import { createHash, pbkdf2Sync } from "node:crypto";
import { execFileSync } from "node:child_process";
import { cpSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, statSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join, resolve } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import {
  APP_DEV_OUTPUT,
  APP_DEV_SECRETS,
  CLIENTSLEUTEL_UITVOER,
  COMPOSE_ENV,
  COMPOSE_ENV_EXAMPLE,
  DEMO_BRP_UITVOER,
  DEMO_TENANTS_UITVOER,
  DEV_BROKER_URL,
  DIGID_SIM_UITVOER,
  REALM_UITVOER,
  SECRET_NAMES,
  TEMPLATES,
  devSetup,
  djangoPasswordHash,
  generateSecrets,
  render,
  gebruikerVoor,
  withManagedBlock,
} from "./dev-setup.mjs";

const OIN = "00000099000000000001";
const WIJDE_VELD = "00000099000000000002";
const repoRoot = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const git = (...args) => execFileSync("git", args, { cwd: repoRoot, encoding: "utf8" });

// Voorheen ingecheckte waarden voor Keycloak en :app; mogen nergens in tracked bestanden terugkomen.
// In stukken, zodat dit testbestand zelf geen van de oude secrets als geheel bevat.
const LEGACY_SECRETS = [["ookVRUAx", "mEWMcosfcGR5nxeoUC4Rgwbc"], ["lR2hhFRHraNwIbNf", "hlNivVIMdJkTqq6s"]].map((parts) => parts.join(""));

function scratchRoot() {
  const root = mkdtempSync(join(tmpdir(), "dev-setup-"));
  for (const path of [...TEMPLATES.map((t) => t.template), COMPOSE_ENV_EXAMPLE]) {
    mkdirSync(dirname(join(root, path)), { recursive: true });
    cpSync(join(repoRoot, path), join(root, path));
  }
  cpSync(join(repoRoot, "docker-compose/imports/tenants"), join(root, "docker-compose/imports/tenants"), { recursive: true });
  cpSync(join(repoRoot, "docker-compose/imports/haalcentraal"), join(root, "docker-compose/imports/haalcentraal"), { recursive: true });
  return root;
}

const fixed = (n) => Object.fromEntries(SECRET_NAMES.map((name) => [name, `${name}-${n}`]));

test("generateSecrets geeft per naam een sterk, uniek geheim", () => {
  const a = generateSecrets();
  const b = generateSecrets();
  for (const name of SECRET_NAMES) {
    assert.match(a[name], /^[A-Za-z0-9_-]{32}$/);
    assert.notEqual(a[name], b[name]);
  }
  assert.equal(new Set(Object.values(a)).size, SECRET_NAMES.length);
});

test("render vervangt placeholders en weigert onbekende", () => {
  assert.equal(render("a={{X}};b={{X}}", { X: "1" }), "a=1;b=1");
  assert.throws(() => render("{{ONBEKEND}}", {}, "t"), /t: onbekende placeholder \{\{ONBEKEND\}\}/);
  assert.equal(render("${client_realm-management}", {}), "${client_realm-management}");
});

test("withManagedBlock behoudt eigen regels en vervangt het blok bij herhaling", () => {
  const eerste = withManagedBlock("RUN_MODE=local\n", fixed(1));
  const tweede = withManagedBlock(eerste, fixed(2));
  assert.match(tweede, /^RUN_MODE=local\n/);
  assert.equal(tweede.match(/KEYCLOAK_DB_PASSWORD=/g).length, 1);
  assert.match(tweede, /KEYCLOAK_DB_PASSWORD=KEYCLOAK_DB_PASSWORD-2/);
});

test("withManagedBlock zet LOCAL_UID en LOCAL_GID zodat de container de 0600-clientsleutel kan lezen", () => {
  const blok = withManagedBlock("RUN_MODE=local\n", fixed(1), { uid: 1234, gid: 5678 });
  assert.match(blok, /^LOCAL_UID=1234$/m);
  assert.match(blok, /^LOCAL_GID=5678$/m);
  assert.doesNotMatch(withManagedBlock("", fixed(1), {}), /LOCAL_UID/, "zonder uid (Windows) valt compose terug op 1000");
});

test("gebruikerVoor weigert uid 0 en laat Windows (geen uid) door", () => {
  assert.throws(() => gebruikerVoor(0, 0), /root/);
  assert.deepEqual(gebruikerVoor(1000, 1001), { uid: 1000, gid: 1001 });
  assert.deepEqual(gebruikerVoor(undefined, undefined), {});
});

test("devSetup rendert dezelfde waarden in realm, compose en :app", () => {
  const root = scratchRoot();
  try {
    const secrets = generateSecrets();
    devSetup(root, secrets);
    const read = (p) => readFileSync(join(root, p), "utf8");

    // De realms worden uit het tenantbestand gegenereerd; keycloak-config-cli leest de geheimen uit de omgeving (compose),
    // dus het realm bevat alleen een verwijzing en .env bevat de waarde.
    const realm = JSON.parse(read(REALM_UITVOER(OIN)));
    assert.equal(realm.clients.find((c) => c.clientId === "nl-portal-m2m"), undefined, "er is geen m2m-client en dus geen clientgeheim");
    assert.equal(realm.displayName, "Gemeente De Bosrand");
    assert.match(read(COMPOSE_ENV), new RegExp("^REDIS_PASSWORD=" + secrets.REDIS_PASSWORD + "$", "m"));
    assert.ok(!JSON.stringify(realm).includes(secrets.REDIS_PASSWORD));
    // Redis-ACL: allowlist, en het wachtwoord alleen als SHA-256 in het ACL-bestand (#551)
    const acl = read("docker-compose/.generated/redis/users.acl");
    assert.ok(!acl.includes(secrets.REDIS_PASSWORD), "het wachtwoord staat niet leesbaar in het ACL-bestand");
    assert.match(acl, new RegExp("^user nlportal on #" + createHash("sha256").update(secrets.REDIS_PASSWORD).digest("hex") + " ", "m"));
    assert.match(acl, /^user default off$/m);
    assert.match(acl, / -@all /, "alleen de commando's die Spring Session nodig heeft");
    assert.ok(!acl.includes("+@all"));

    // Het sleutelpaar van nl-portal-backend: de private JWK in de gitignored map voor de backend, de publieke in het realm.
    const prive = JSON.parse(read(CLIENTSLEUTEL_UITVOER(OIN)));
    const jwks = JSON.parse(realm.clients.find((c) => c.clientId === "nl-portal-backend").attributes["jwks.string"]);
    assert.deepEqual(jwks.keys.map((k) => k.kid), [prive.kid]);
    assert.equal(jwks.keys[0].n, prive.n);
    assert.equal(jwks.keys[0].d, undefined);
    assert.equal(prive.alg, "PS256");
    assert.ok(prive.d);
    // Alleen de eigenaar leest de private sleutel (POSIX; Windows kent deze modus niet).
    if (process.platform !== "win32") assert.equal(statSync(join(root, CLIENTSLEUTEL_UITVOER(OIN))).mode & 0o777, 0o600);
    assert.match(read("backend/app/.env.properties"), new RegExp("^REDIS_PASSWORD=" + secrets.REDIS_PASSWORD + "$", "m"));
    assert.match(read("backend/app/.env.properties"), /^REDIS_SSL=false$/m, "bootRun op de host praat met de TLS-loze Redis van de compose");
    assert.doesNotMatch(read(APP_DEV_OUTPUT), /KEYCLOAK_CLIENT_SECRET/);
    assert.match(read(APP_DEV_OUTPUT), /^REDIS_SSL=false$/m, "app-dev bootRun op de host praat met de TLS-loze Redis");
    assert.match(read(APP_DEV_OUTPUT), /^REDIS_USERNAME=nlportal$/m, "de default-gebruiker van de Redis-ACL staat uit");
    assert.match(
      read("backend/app/.env.properties"),
      new RegExp(`^NL_PORTAL_GEHEIMEN_00000099000000000001_ZAKEN_SECRET=${secrets.OPENZAAK_NLPORTAL_SECRET}$`, "m"),
    );
    for (const name of APP_DEV_SECRETS) assert.match(read(APP_DEV_OUTPUT), new RegExp(`^${name}=${secrets[name]}$`, "m"));

    // Open Zaak, Objects, Open Notificaties, Open Klant en Open Product delen de JWT-secrets en tokens
    // met elkaar en met de backend.
    const gegenereerd = (p) => read(`docker-compose/.generated/${p}/configuration.json`);
    assert.ok(gegenereerd("openzaak").includes(secrets.OPENZAAK_NLPORTAL_SECRET));
    assert.ok(gegenereerd("openzaak").includes(secrets.NOTIFICATIES_OPENZAAK_SECRET));
    assert.ok(gegenereerd("open-notificaties").includes(secrets.NOTIFICATIES_OPENZAAK_SECRET));
    assert.ok(gegenereerd("open-notificaties").includes(secrets.NOTIFICATIES_OBJECTS_SECRET));
    assert.ok(gegenereerd("open-object").includes(secrets.NOTIFICATIES_OBJECTS_SECRET));
    assert.ok(gegenereerd("open-object").includes(secrets.OBJECTS_API_TOKEN));
    assert.ok(gegenereerd("openklant-2").includes(secrets.OPENKLANT_API_TOKEN));
    assert.ok(gegenereerd("openproduct").includes(secrets.OPENPRODUCT_API_TOKEN));
    for (const { output } of TEMPLATES.filter((t) => t.output.endsWith(".json"))) JSON.parse(read(output));

    // De Open Klant-beheerder krijgt een Django-wachtwoordhash van het gegenereerde wachtwoord.
    const hashWaarde = JSON.parse(read("docker-compose/.generated/openklant-2/admin_user.json"))[0].fields.password;
    const [algoritme, iteraties, salt, hash] = hashWaarde.split("$");
    assert.equal(algoritme, "pbkdf2_sha256");
    assert.equal(hash, pbkdf2Sync(secrets.OPENKLANT_ADMIN_PASSWORD, salt, Number(iteraties), 32, "sha256").toString("base64"));
    for (const name of SECRET_NAMES) assert.match(read(COMPOSE_ENV), new RegExp(`^${name}=${secrets[name]}$`, "m"));
    for (const { output } of TEMPLATES) assert.doesNotMatch(read(output), /\{\{[A-Z_]+\}\}/);

    // Opnieuw uitvoeren geeft een verse omgeving.
    const again = generateSecrets();
    devSetup(root, again);
    assert.notEqual(JSON.parse(read(CLIENTSLEUTEL_UITVOER(OIN))).kid, prive.kid);
    assert.ok(!read(COMPOSE_ENV).includes(secrets.KEYCLOAK_DB_PASSWORD));
    assert.ok(read(COMPOSE_ENV).includes(again.KEYCLOAK_DB_PASSWORD));
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test("devSetup maakt per tenant een eigen realm, sleutelpaar en demo-burger: De Bosrand en Het Wijde Veld delen niets (#522)", () => {
  const root = scratchRoot();
  try {
    devSetup(root, generateSecrets());
    const lees = (p) => JSON.parse(readFileSync(join(root, p), "utf8"));
    const bosrand = lees(REALM_UITVOER(OIN));
    const wijdeVeld = lees(REALM_UITVOER(WIJDE_VELD));
    const tenant = (oin) => readFileSync(join(root, `docker-compose/imports/tenants/${oin}.yaml`), "utf8");

    // De realmnaam van de tweede tenant is zijn OIN (ADR 0021 besluit 3); De Bosrand houdt de bestaande naam.
    assert.equal(bosrand.realm, "nlportal");
    assert.equal(wijdeVeld.realm, WIJDE_VELD);
    assert.equal(wijdeVeld.displayName, "Gemeente Het Wijde Veld");
    // De issuer in het tenantbestand is de realm die dev:setup maakt: anders weigert de backend elke login.
    assert.ok(tenant(OIN).includes(`issuer: http://localhost:8082/realms/${bosrand.realm}
`));
    assert.ok(tenant(WIJDE_VELD).includes(`issuer: http://localhost:8082/realms/${wijdeVeld.realm}
`));

    // Elke realm kent alleen de redirect van het eigen domein en zijn eigen clientsleutel.
    const client = (r) => r.clients.find((c) => c.clientId === "nl-portal-backend");
    assert.deepEqual(client(wijdeVeld).redirectUris, [`http://hetwijdeveld.localhost:3000/login/oauth2/code/${WIJDE_VELD}`]);
    assert.ok(client(bosrand).redirectUris.every((uri) => !uri.includes("hetwijdeveld")));
    const kid = (r) => JSON.parse(client(r).attributes["jwks.string"]).keys.map((k) => k.kid);
    assert.deepEqual(kid(wijdeVeld), [lees(CLIENTSLEUTEL_UITVOER(WIJDE_VELD)).kid]);
    assert.notDeepEqual(kid(wijdeVeld), kid(bosrand));

    // Elke gemeente heeft zijn eigen demo-burger met een eigen BSN.
    const bsn = (r) => r.users.map((u) => u.attributes.bsn[0]);
    assert.deepEqual(bsn(bosrand), ["999993847"]);
    assert.deepEqual(bsn(wijdeVeld), ["999993653"]);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test("de DigiD-simulator (#492): het realm van een tenant koppelt aan het simulatorrealm, dat precies die realms als SAML-client kent", () => {
  const root = scratchRoot();
  try {
    const uit = devSetup(root, generateSecrets());
    const lees = (p) => JSON.parse(readFileSync(join(root, p), "utf8"));
    const sim = lees(DIGID_SIM_UITVOER);
    assert.ok(uit.includes(DIGID_SIM_UITVOER));
    assert.equal(sim.realm, "digid-sim");
    for (const oin of [OIN, WIJDE_VELD]) {
      const realm = lees(REALM_UITVOER(oin));
      const digid = realm.identityProviders.find((i) => i.alias === "digid");
      assert.ok(digid, `${oin} heeft de koppeling digid`);
      assert.equal(digid.config.singleSignOnServiceUrl, `${DEV_BROKER_URL}/realms/digid-sim/protocol/saml`);
      assert.equal(digid.config.idpEntityId, `${DEV_BROKER_URL}/realms/digid-sim`);
      assert.equal(digid.config.validateSignature, "true");
      assert.equal(digid.config.signingCertificate, sim.components["org.keycloak.keys.KeyProvider"][0].config.certificate[0]);
      assert.ok(sim.clients.some((c) => c.clientId === digid.config.entityId), `de simulator kent de service provider van ${realm.realm}`);
    }
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test("zonder tenant met digid komt er geen simulatorrealm", () => {
  const root = scratchRoot();
  try {
    const basis = join(root, "docker-compose/imports/tenants/base.yaml");
    writeFileSync(basis, readFileSync(basis, "utf8").replace("[gebruikersnaam, digid]", "[gebruikersnaam]"));
    const uit = devSetup(root, generateSecrets());
    assert.ok(!uit.includes(DIGID_SIM_UITVOER));
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test("djangoPasswordHash geeft het Django-formaat met een verse salt", () => {
  const a = djangoPasswordHash("x", undefined, 1000);
  const b = djangoPasswordHash("x", undefined, 1000);
  assert.match(a, /^pbkdf2_sha256\$1000\$[0-9a-f]{24}\$[A-Za-z0-9+/]{43}=$/);
  assert.notEqual(a, b);
});

test("rooktest: gegenereerde bestanden zijn gitignored", () => {
  const outputs = [...TEMPLATES.map((t) => t.output), REALM_UITVOER(OIN), CLIENTSLEUTEL_UITVOER(OIN), DIGID_SIM_UITVOER, REALM_UITVOER(WIJDE_VELD), CLIENTSLEUTEL_UITVOER(WIJDE_VELD), APP_DEV_OUTPUT, COMPOSE_ENV];
  const ignored = git("check-ignore", ...outputs).split(/\r?\n/).filter(Boolean);
  assert.deepEqual([...ignored].sort(), [...outputs].sort());
});

test("rooktest: geen vaste secrets in tracked bestanden", () => {
  const tracked = git("ls-files").split(/\r?\n/).filter(Boolean);
  for (const { output } of TEMPLATES) assert.ok(!tracked.includes(output), `${output} is ingecheckt`);
  for (const path of tracked.filter((p) => p.startsWith("docker-compose/imports/keycloak/"))) {
    assert.fail(`${path}: realms horen als template onder keycloak/realm-template/`);
  }
  for (const path of tracked) {
    let text;
    try {
      text = readFileSync(join(repoRoot, path), "utf8");
    } catch {
      continue;
    }
    for (const secret of LEGACY_SECRETS) assert.ok(!text.includes(secret), `${path} bevat een vast Keycloak-secret`);
  }
  for (const { template } of TEMPLATES.filter((t) => t.template.endsWith(".json"))) {
    assert.doesNotMatch(readFileSync(join(repoRoot, template), "utf8"), /"privateKey"/, `${template} bevat sleutelmateriaal`);
  }
});

test("elke verplichte compose-variabele wordt door dev:setup of .env.example gedekt", () => {
  const composeMap = join(repoRoot, "docker-compose");
  const bestanden = readdirSync(composeMap).filter((naam) => /^(docker-)?compose.*\.ya?ml$/.test(naam));
  assert.ok(bestanden.length > 0, "geen compose-bestanden gevonden");
  const example = readFileSync(join(repoRoot, COMPOSE_ENV_EXAMPLE), "utf8");
  const inExample = new Set([...example.matchAll(/^#?([A-Z][A-Z0-9_]*)=/gm)].map((m) => m[1]));
  const gedekt = new Set([...SECRET_NAMES, ...inExample]);
  const ongedekt = [];
  for (const naam of bestanden) {
    for (const m of readFileSync(join(composeMap, naam), "utf8").matchAll(/\$\{([A-Z][A-Z0-9_]*):\?/g)) {
      if (!gedekt.has(m[1])) ongedekt.push(`${naam}: ${m[1]}`);
    }
  }
  assert.deepEqual(ongedekt, [], "verplichte variabelen die dev:setup niet vult; draai de stack anders nooit op een schone checkout");
});

test("zonder Ver.iD-gegevens in docker-compose/.env staat verid niet in het realm en komt er geen demo-BRP-bestand", () => {
  const root = scratchRoot();
  try {
    const uit = devSetup(root, generateSecrets());
    const realm = JSON.parse(readFileSync(join(root, REALM_UITVOER(OIN)), "utf8"));
    assert.equal(realm.identityProviders.find((i) => i.alias === "yivi"), undefined);
    assert.ok(!uit.includes(DEMO_TENANTS_UITVOER + "/base.yaml"));
    assert.ok(!uit.includes(DEMO_BRP_UITVOER));
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test("met KEYCLOAK_VERID_CLIENT_ID en DEMO_BSN in .env: verid in het realm en Merel Kooyman onder het demo-BSN in de mock-data", () => {
  const root = scratchRoot();
  try {
    writeFileSync(join(root, COMPOSE_ENV), "KEYCLOAK_VERID_CLIENT_ID=client-1\nKEYCLOAK_VERID_CLIENT_SECRET=geheim\nDEMO_BSN=111222333\n");
    const uit = devSetup(root, generateSecrets());
    const realm = JSON.parse(readFileSync(join(root, REALM_UITVOER(OIN)), "utf8"));
    assert.ok(realm.identityProviders.some((i) => i.alias === "yivi"));
    // De BFF krijgt een gegenereerde tenantvariant met yivi erbij; het tracked bestand blijft ongewijzigd.
    const variant = readFileSync(join(root, DEMO_TENANTS_UITVOER, "base.yaml"), "utf8");
    assert.match(variant, /^inlogmiddelen: \[gebruikersnaam, digid, yivi\]$/m);
    assert.ok(uit.includes(DEMO_TENANTS_UITVOER + "/base.yaml"));
    assert.ok(readFileSync(join(root, DEMO_TENANTS_UITVOER, "00000099000000000001.yaml"), "utf8").includes("Gemeente De Bosrand"));
    const mock = JSON.parse(readFileSync(join(root, DEMO_BRP_UITVOER), "utf8"));
    assert.equal(mock.at(-1).burgerservicenummer, "111222333");
    assert.ok(uit.includes(DEMO_BRP_UITVOER));
    // Eigen regels in .env blijven staan en het BSN komt nergens in het realm.
    assert.match(readFileSync(join(root, COMPOSE_ENV), "utf8"), /^DEMO_BSN=111222333$/m);
    assert.ok(!JSON.stringify(realm).includes("111222333"));
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test("een ongeldig DEMO_BSN laat dev:setup falen zonder het BSN te noemen", () => {
  const root = scratchRoot();
  try {
    writeFileSync(join(root, COMPOSE_ENV), "DEMO_BSN=123456789\n");
    assert.throws(() => devSetup(root, generateSecrets()), (e) => /DEMO_BSN/.test(e.message) && !e.message.includes("123456789"));
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});
