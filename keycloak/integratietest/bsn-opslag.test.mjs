// Integratietest van #1317: na een DigiD-login (OIDC, de gesimuleerde broker Signicat) staat het BSN niet in de Keycloak-database.
// Het BSN gaat alleen via de sessienotitie `nin` naar de userinfo. In Keycloak 26 schrijft de functie `persistent-user-sessions` die sessie,
// met haar notities en het ID-token van de broker, naar de tabel `offline_user_session`; die functie staat daarom uit (compose.yaml,
// `--features-disabled=persistent-user-sessions`). De test doorzoekt de hele database, ook de JWT's erin (het BSN staat daar base64-gecodeerd).
// De rijen van het gesimuleerde DigiD-realm `idp-sim` (testgebruikers met een BSN-attribuut) tellen niet mee: dat is de nepbron, geen portaalgegeven.
import { before, describe, it } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { deletePortalUsers, exchange, login, userinfo, waitForKeycloak } from "./stack.mjs";

const DOCKER = process.env.DOCKER_BIN ?? "docker";
const BSN = "999990008";

const psql = (sql) => {
  const r = spawnSync(DOCKER, ["exec", "nlp-keycloak-it-database-1", "psql", "-U", "keycloak", "-d", "keycloak", "-At", "-c", sql], { encoding: "utf8", maxBuffer: 256 * 1024 * 1024 });
  assert.equal(r.status, 0, r.stderr);
  return r.stdout;
};

/** De hele database als tekst, behalve de rijen van het simulatorrealm; dat geeft ook de tabelnaam bij een treffer. */
function dump() {
  const tabellen = psql("select tablename from pg_tables where schemaname = 'public' order by 1").split("\n").filter(Boolean);
  const simRealm = psql("select id from realm where name = 'idp-sim'").trim();
  const resultaat = [];
  for (const tabel of tabellen) {
    let sql = `select t::text from ${tabel} t`;
    if (tabel === "user_attribute") sql = `select t::text from user_attribute t join user_entity u on u.id = t.user_id where u.realm_id <> '${simRealm}'`;
    if (tabel === "user_entity") sql = `select t::text from user_entity t where t.realm_id <> '${simRealm}'`;
    if (tabel === "federated_identity") sql = `select t::text from federated_identity t join user_entity u on u.id = t.user_id where u.realm_id <> '${simRealm}'`;
    for (const rij of psql(sql).split("\n").filter(Boolean)) resultaat.push({ tabel, rij });
  }
  return resultaat;
}

/** Elke JWT in een rij, met de payload leesbaar gemaakt, zodat een BSN in een opgeslagen token ook opvalt. */
function metTokens(rij) {
  const uitgepakt = [rij];
  for (const [jwt] of rij.matchAll(/eyJ[\w-]{5,}\.[\w-]{5,}\.[\w-]*/g)) {
    for (const deel of jwt.split(".").slice(0, 2)) uitgepakt.push(Buffer.from(deel, "base64url").toString("utf8"));
  }
  return uitgepakt.join("\n");
}

before(async () => {
  await waitForKeycloak();
  await deletePortalUsers();
});

describe("BSN staat niet in de Keycloak-database (#1317)", () => {
  it("na een DigiD-login staat het BSN nergens in de database, ook niet in een opgeslagen token, en toch levert de userinfo het", async () => {
    const body = await exchange(await login({ idp: "digid", username: "jan", password: "jan" }));
    assert.equal((await userinfo(body.access_token)).nin, BSN, "de userinfo levert het BSN nog wel (de sessie leeft in het geheugen)");

    const treffers = dump().filter(({ rij }) => metTokens(rij).includes(BSN));
    assert.deepEqual(treffers.map((t) => t.tabel), [], "het BSN staat in de database");
  });

  it("er staan geen gebruikerssessies in de database: de sessie, met haar notities, blijft in het geheugen", async () => {
    await exchange(await login({ idp: "digid", username: "jan", password: "jan" }));
    assert.equal(psql("select count(*) from offline_user_session").trim(), "0");
    assert.equal(psql("select count(*) from offline_client_session").trim(), "0");
  });

  it("het realm bewaart het BSN ook niet als gebruikersattribuut of in de koppeling", async () => {
    await exchange(await login({ idp: "digid", username: "jan", password: "jan" }));
    const portalRealm = psql("select id from realm where name = 'portal'").trim();
    const koppeling = psql(`select federated_user_id || '|' || coalesce(federated_username, '') from federated_identity f join user_entity u on u.id = f.user_id where u.realm_id = '${portalRealm}'`);
    assert.ok(koppeling.trim().length > 0, "de koppeling bestaat");
    assert.ok(!koppeling.includes(BSN), "het BSN staat in federated_identity");
    const attributen = psql(`select a.name from user_attribute a join user_entity u on u.id = a.user_id where u.realm_id = '${portalRealm}'`);
    assert.ok(!/nin|bsn|subject/i.test(attributen), `een BSN-attribuut bij een portaalgebruiker: ${attributen}`);
  });
});
