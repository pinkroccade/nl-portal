import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { flagKeys, flagProblemen, flagStates, trackedFlagFiles } from "./check-flag-files.mjs";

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
