// Pariteit met de Kotlin-lezer (`TenantFileLoader`): beide lezen hetzelfde corpus in
// backend/core/src/test/resources/tenantbestand-pariteit en moeten dezelfde uitkomst geven. Het Kotlin-zusterstuk is
// TenantFileParityTest. Zie site/hosting-en-configuratie/tenantbestand-flag-en-secret-store.md#het-toegestane-yaml-subset.
import assert from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { parseTenantYaml, voegTenantSamen } from "./tenantbestand.mjs";

const repoRoot = resolve(dirname(fileURLToPath(import.meta.url)), "..", "..");
const corpus = join(repoRoot, "backend", "core", "src", "test", "resources", "tenantbestand-pariteit");
const lees = (...delen) => readFileSync(join(corpus, ...delen), "utf8");
const namen = (map, extensie) => readdirSync(join(corpus, map)).filter((n) => n.endsWith(extensie)).map((n) => n.slice(0, -extensie.length)).sort();

test("het corpus is niet leeg", () => {
  assert.ok(namen("geldig", ".yaml").length > 5);
  assert.ok(namen("geweigerd", ".yaml").length > 5);
  assert.ok(namen("scriptsweigeren", ".yaml").length > 5);
});

for (const naam of namen("geldig", ".yaml")) {
  test(`geldig/${naam}: de scriptlezer geeft dezelfde waarden als het verwachte resultaat`, () => {
    assert.deepStrictEqual(parseTenantYaml(lees("geldig", `${naam}.yaml`)), JSON.parse(lees("geldig", `${naam}.json`)));
  });
}

for (const naam of namen("geweigerd", ".yaml")) {
  test(`geweigerd/${naam}: de scriptlezer weigert wat ook de Kotlin-lezer weigert`, () => {
    assert.throws(() => parseTenantYaml(lees("geweigerd", `${naam}.yaml`)), /Regel \d+/);
  });
}

for (const naam of namen("scriptsweigeren", ".yaml")) {
  test(`scriptsweigeren/${naam}: de scriptlezer weigert wat de Kotlin-lezer (YAML 1.1) nog toestaat`, () => {
    assert.throws(() => parseTenantYaml(lees("scriptsweigeren", `${naam}.yaml`)), /Regel \d+/);
  });
}

const echt = JSON.parse(lees("echt", "bestanden.json"));
for (const [naam, pad] of Object.entries(echt)) {
  test(`echt/${naam}: ${pad} geeft dezelfde waarden als de Kotlin-lezer`, () => {
    assert.deepStrictEqual(parseTenantYaml(readFileSync(join(repoRoot, pad), "utf8")), JSON.parse(lees("echt", `${naam}.json`)));
  });
}
