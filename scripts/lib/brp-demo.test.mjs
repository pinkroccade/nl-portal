import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { geldigBsn, maakDemoBrpData } from "./brp-demo.mjs";

const REPO = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const BASIS = JSON.parse(readFileSync(join(REPO, "docker-compose/imports/haalcentraal/personen-test-data.json"), "utf8"));
const MEREL = "999993847";

test("geldigBsn past de elfproef toe op precies negen cijfers", () => {
  assert.equal(geldigBsn(MEREL), true);
  for (const fout of ["123456789", "12345678", "1234567890", "99999384a", "", undefined, 999993847]) assert.equal(geldigBsn(fout), false, String(fout));
});

test("maakDemoBrpData voegt Merel Kooyman toe onder het demo-BSN en laat de bestaande personen ongemoeid", () => {
  const eigen = "111222333";
  assert.equal(geldigBsn(eigen), true);
  const uit = maakDemoBrpData(BASIS, eigen);
  assert.equal(uit.length, BASIS.length + 1);
  assert.deepEqual(uit.slice(0, BASIS.length), BASIS);
  const nieuw = uit.at(-1);
  assert.equal(nieuw.burgerservicenummer, eigen);
  assert.equal(nieuw.naam.geslachtsnaam, "Kooyman");
  assert.equal(new Set(uit.map((p) => p.aNummer)).size, uit.length, "aNummer moet uniek zijn");
});

test("maakDemoBrpData weigert een ongeldig of al bestaand BSN en een basis zonder Merel", () => {
  assert.throws(() => maakDemoBrpData(BASIS, "123456789"), /BSN/);
  assert.throws(() => maakDemoBrpData(BASIS, MEREL), /bestaat al/);
  assert.throws(() => maakDemoBrpData(BASIS.slice(1), "111222333"), /999993847/);
});
