import { test } from "node:test";
import assert from "node:assert/strict";
import { sectieVan, controleer, isStrikt } from "./check-upgrade-notes.mjs";

const changelog = [
  "# Changelog",
  "",
  "## 0.9.1",
  "",
  "Alleen documentatie.",
  "",
  "## 0.10.0",
  "",
  "**Toevoegen:** niets.",
  "",
  "**Wijzigen:** niets.",
  "",
  "**Opruimen:** haal `backend.modules.formulieren` uit je values.",
].join("\n");

test("sectieVan geeft de tekst van de sectie van de opgegeven chartversie", () => {
  assert.match(sectieVan(changelog, "0.10.0"), /Opruimen/);
  assert.doesNotMatch(sectieVan(changelog, "0.9.1"), /Opruimen/);
});

test("sectieVan geeft null als de versie niet in de changelog staat", () => {
  assert.equal(sectieVan(changelog, "0.11.0"), null);
});

test("een wijziging van values of schema vraagt alle drie de labels in de sectie van de chartversie", () => {
  const sectie = "Alleen **Toevoegen:** iets.";
  const { problemen } = controleer({ files: ["helm/nl-portal/values.yaml"], changelog: `## 0.11.0\n\n${sectie}`, chartVersion: "0.11.0", releaseNotes: {} });
  assert.equal(problemen.length, 1);
  assert.match(problemen[0], /Wijzigen/);
  assert.match(problemen[0], /Opruimen/);
});

test("alle labels aanwezig geeft geen problemen", () => {
  const { problemen } = controleer({ files: ["helm/nl-portal/values.schema.json"], changelog, chartVersion: "0.10.0", releaseNotes: {} });
  assert.deepEqual(problemen, []);
});

test("een ontbrekende changelogsectie voor de chartversie is een probleem bij een values-wijziging", () => {
  const { problemen } = controleer({ files: ["helm/nl-portal/values.yaml"], changelog, chartVersion: "0.11.0", releaseNotes: {} });
  assert.match(problemen[0], /0\.11\.0/);
});

test("zonder wijziging van values of schema is er niets te controleren", () => {
  const { problemen } = controleer({ files: ["helm/nl-portal/templates/deployment.yaml"], changelog, chartVersion: "0.11.0", releaseNotes: {} });
  assert.deepEqual(problemen, []);
});

test("een gewijzigde app-release-note noemt requiredChartVersion", () => {
  const pad = "site/development/release-notes/4.x.x/4.1.0/release-notes.md";
  const zonder = controleer({ files: [pad], changelog, chartVersion: "0.10.0", releaseNotes: { [pad]: "# NL-Portal 4.1.0" } });
  assert.match(zonder.problemen[0], /requiredChartVersion/);
  const met = controleer({ files: [pad], changelog, chartVersion: "0.10.0", releaseNotes: { [pad]: "requiredChartVersion: 0.10.0 (minimaal)" } });
  assert.deepEqual(met.problemen, []);
});

test("het sjabloon van de release-notes valt buiten de controle", () => {
  const pad = "site/development/release-notes/template/release-notes.md";
  const { problemen } = controleer({ files: [pad], changelog, chartVersion: "0.10.0", releaseNotes: { [pad]: "# x" } });
  assert.deepEqual(problemen, []);
});

test("de placeholder uit het sjabloon telt niet als requiredChartVersion", () => {
  const pad = "site/development/release-notes/4.x.x/4.1.0/release-notes.md";
  const { problemen } = controleer({ files: [pad], changelog, chartVersion: "0.10.0", releaseNotes: { [pad]: "requiredChartVersion: x.y.z" } });
  assert.match(problemen[0], /requiredChartVersion/);
});

test("de check faalt vanaf chart 1.0.0 of met de override, en waarschuwt daarvoor", () => {
  assert.equal(isStrikt("0.10.1", undefined), false);
  assert.equal(isStrikt("0.10.1", "true"), true);
  assert.equal(isStrikt("1.0.0", undefined), true);
  assert.equal(isStrikt("2.3.1", "false"), true);
});
