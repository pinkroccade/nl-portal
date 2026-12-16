import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { execFileSync } from "node:child_process";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { MEEGELEVERD, backendBronnen, catalogusProblemen, codeFlags, codeProblemen, onbekendeFlags, flagKeys, flagProblemen, flagStates, trackedFlagFiles } from "./check-flag-files.mjs";

const geldig = {
  flags: { "permission.x.enabled": { state: "ENABLED", variants: { on: true, off: false }, defaultVariant: "off" } },
};
const met = (flag) => ({ flags: { "permission.x.enabled": { ...geldig.flags["permission.x.enabled"], ...flag } } });
const zonder = (sleutel) => {
  const { [sleutel]: _weg, ...rest } = geldig.flags["permission.x.enabled"];
  return { flags: { "permission.x.enabled": rest } };
};

test("een geldig flagbestand geeft geen problemen", () => {
  assert.deepEqual(flagProblemen(geldig), []);
});

test("state BAD wordt geweigerd", () => {
  const [p] = flagProblemen(met({ state: "BAD" }));
  assert.match(p, /permission\.x\.enabled.*state.*BAD/);
});

test("een flag zonder variants wordt geweigerd", () => {
  assert.match(flagProblemen(zonder("variants")).join("\n"), /variants/);
});

test("een flag met lege variants wordt geweigerd", () => {
  assert.match(flagProblemen(met({ variants: {} })).join("\n"), /variants/);
});

test("een flag zonder state of defaultVariant wordt geweigerd", () => {
  assert.match(flagProblemen(zonder("state")).join("\n"), /state/);
  assert.match(flagProblemen(zonder("defaultVariant")).join("\n"), /defaultVariant/);
});

test("een defaultVariant die niet in variants staat wordt geweigerd", () => {
  const [p] = flagProblemen(met({ defaultVariant: "aan" }));
  assert.match(p, /permission\.x\.enabled.*defaultVariant.*aan.*off, on/);
});

test("een bestand zonder flags-object wordt geweigerd", () => {
  assert.match(flagProblemen({ vlaggen: {} }).join("\n"), /flags/);
  assert.match(flagProblemen([]).join("\n"), /object/);
});

test("de toegestane states komen uit het chart-schema, zodat chart en CI-controle niet uiteenlopen", () => {
  const schema = JSON.parse(
    readFileSync(join(dirname(fileURLToPath(import.meta.url)), "..", "helm", "nl-portal", "values.schema.json"), "utf8"),
  );
  assert.deepEqual(flagStates(), schema.properties.backend.properties.featureFlags.properties.flags.additionalProperties.properties.state.enum);
});

test("de flagbestanden van de repo zelf zijn geldig", () => {
  const bestanden = trackedFlagFiles();
  assert.ok(bestanden.length >= 3, "verwacht minstens de compose- en backend-flagbestanden");
  for (const b of bestanden) {
    assert.deepEqual(flagProblemen(JSON.parse(readFileSync(b, "utf8"))), [], b);
  }
});

test("een typefout in een flagsleutel (targetting) wordt geweigerd", () => {
  const p = flagProblemen(met({ targetting: { if: [true, "on", "off"] } })).join("\n");
  assert.match(p, /permission\.x\.enabled.*targetting/);
});

test("een onbekende topsleutel wordt geweigerd, de bekende niet", () => {
  assert.match(flagProblemen({ ...geldig, vlaggen: {} }).join("\n"), /vlaggen/);
  assert.deepEqual(flagProblemen({ ...geldig, $schema: "x", $evaluators: {}, metadata: {} }), []);
});

test("de toegestane sleutels komen uit het chart-schema, zodat script en chart niet uiteenlopen", () => {
  const schema = JSON.parse(
    readFileSync(join(dirname(fileURLToPath(import.meta.url)), "..", "helm", "nl-portal", "values.schema.json"), "utf8"),
  );
  const ff = schema.properties.backend.properties.featureFlags;
  assert.deepEqual(flagKeys().top.sort(), Object.keys(ff.properties).sort());
  assert.deepEqual(flagKeys().flag.sort(), Object.keys(ff.properties.flags.additionalProperties.properties).sort());
  assert.equal(ff.properties.flags.additionalProperties.additionalProperties, false);
});

// Catalogus (#669, ADR 0020): owner, type, description en expires staan als metadata per flag in het flagbestand.
const VANDAAG = new Date("2026-12-15");
const catalogusFlag = (metadata) => ({
  flags: {
    "release.x.nieuw": { state: "ENABLED", variants: { on: true, off: false }, defaultVariant: "off", ...(metadata === undefined ? {} : { metadata }) },
  },
});
const volledig = { owner: "platformteam", type: "permission", description: "Zet module x aan." };

test("een flag met owner, type en description voldoet aan de catalogus", () => {
  assert.deepEqual(catalogusProblemen(catalogusFlag(volledig), VANDAAG), []);
});

test("een flag zonder metadata, owner, type of description wordt geweigerd", () => {
  assert.match(catalogusProblemen(catalogusFlag(undefined), VANDAAG).join("\n"), /release\.x\.nieuw.*metadata/);
  for (const sleutel of ["owner", "type", "description"]) {
    const { [sleutel]: _weg, ...rest } = volledig;
    assert.match(catalogusProblemen(catalogusFlag(rest), VANDAAG).join("\n"), new RegExp(`release\\.x\\.nieuw.*${sleutel}`));
  }
});

test("een onbekend type wordt geweigerd", () => {
  assert.match(catalogusProblemen(catalogusFlag({ ...volledig, type: "feature" }), VANDAAG).join("\n"), /type.*feature.*permission, ops, release, experiment/);
});

test("een release- of experiment-flag zonder expires wordt geweigerd, een permission- of ops-flag niet", () => {
  for (const type of ["release", "experiment"]) {
    assert.match(catalogusProblemen(catalogusFlag({ ...volledig, type }), VANDAAG).join("\n"), /expires/);
  }
  for (const type of ["permission", "ops"]) {
    assert.deepEqual(catalogusProblemen(catalogusFlag({ ...volledig, type }), VANDAAG), []);
  }
});

test("een verlopen release-flag wordt geweigerd, een flag die vandaag verloopt nog niet", () => {
  assert.match(catalogusProblemen(catalogusFlag({ ...volledig, type: "release", expires: "2026-12-14" }), VANDAAG).join("\n"), /verlopen.*2026-12-14/);
  assert.deepEqual(catalogusProblemen(catalogusFlag({ ...volledig, type: "release", expires: "2026-12-15" }), VANDAAG), []);
});

test("een expires die geen datum is wordt geweigerd", () => {
  assert.match(catalogusProblemen(catalogusFlag({ ...volledig, type: "release", expires: "binnenkort" }), VANDAAG).join("\n"), /expires.*JJJJ-MM-DD/);
});

test("de flagbestanden van de repo zelf voldoen aan de catalogus", () => {
  for (const b of trackedFlagFiles()) {
    assert.deepEqual(catalogusProblemen(JSON.parse(readFileSync(b, "utf8"))), [], b);
  }
});

// Code en catalogus lopen niet uiteen (#669): elke flag in de code staat in het meegeleverde bestand en andersom.
test("codeFlags vindt FeatureFlag-literals, frontendFlag-namen en ModuleFlag-namen, ook via een constante", () => {
  const bronnen = [
    `object Namen { const val NAAM = "payment-direct" }
     private val A = FeatureFlag("ops.afval.zoeken", ToggleType.OPS)
     fun frontendFlag(name: String) = FeatureFlag("ops.frontend.$name", ToggleType.OPS)
     val B = frontendFlag("message-count")`,
    `val C = ModuleFlag("kvk", koppelingen = setOf("kvk"))
     val D = ModuleFlag(
         Namen.NAAM,
         moduleConfiguratie = Namen.NAAM,
     )`,
  ];
  assert.deepEqual(
    [...codeFlags(bronnen)].sort(),
    ["ops.afval.zoeken", "ops.frontend.message-count", "permission.kvk.enabled", "permission.payment-direct.enabled"],
  );
});

test("een flag in de code zonder catalogusregel en een catalogusregel zonder code worden gemeld", () => {
  const bestand = { flags: { "ops.a": {}, "ops.b": {} } };
  const problemen = codeProblemen(bestand, new Set(["ops.a", "ops.c"])).join("\n");
  assert.match(problemen, /ops\.c.*code.*meegeleverde flagbestand/);
  assert.match(problemen, /ops\.b.*flagbestand.*geen code/);
  assert.deepEqual(codeProblemen(bestand, new Set(["ops.a", "ops.b"])), []);
});

test("de flags in de backendcode en het meegeleverde flagbestand zijn dezelfde", () => {
  assert.deepEqual(codeProblemen(JSON.parse(readFileSync(MEEGELEVERD, "utf8")), codeFlags(backendBronnen())), []);
});

test("een niet-bestaande datum wordt geweigerd", () => {
  assert.match(catalogusProblemen(catalogusFlag({ ...volledig, type: "release", expires: "2027-02-30" }), VANDAAG).join("\n"), /expires.*JJJJ-MM-DD/);
});

test("een ontbrekend type wordt als ontbrekend gemeld, niet als ongeldig", () => {
  const { type: _weg, ...rest } = volledig;
  const [p] = catalogusProblemen(catalogusFlag(rest), VANDAAG);
  assert.match(p, /metadata\.type ontbreekt/);
  assert.doesNotMatch(p, /ongeldig/);
});

test("codeFlags leest ook een const val met een type", () => {
  const bron = `object Namen { const val NAAM: String = "payment-direct" }\nval D = ModuleFlag(Namen.NAAM)`;
  assert.deepEqual([...codeFlags([bron])], ["permission.payment-direct.enabled"]);
});

test("een flag in een ander flagbestand die niet in het meegeleverde bestand staat wordt gemeld", () => {
  const meegeleverd = { flags: { "ops.a": {} } };
  assert.match(onbekendeFlags({ flags: { "ops.a": {}, "ops.zzz": {} } }, meegeleverd).join("\n"), /ops\.zzz.*meegeleverde/);
  assert.deepEqual(onbekendeFlags({ flags: { "ops.a": {} } }, meegeleverd), []);
});

test("het script stopt met exitcode 1 en een melding bij een flag zonder eigenaar", () => {
  const map = mkdtempSync(join(tmpdir(), "flags-"));
  const pad = join(map, "x.flagd.json");
  writeFileSync(pad, JSON.stringify({ flags: { "ops.x": { state: "ENABLED", variants: { on: true }, defaultVariant: "on", metadata: { type: "ops", description: "d" } } } }));
  const script = join(dirname(fileURLToPath(import.meta.url)), "check-flag-files.mjs");
  assert.throws(
    () => execFileSync(process.execPath, [script, pad], { stdio: "pipe" }),
    (e) => e.status === 1 && /ops\.x.*owner/.test(String(e.stderr)),
  );
});
