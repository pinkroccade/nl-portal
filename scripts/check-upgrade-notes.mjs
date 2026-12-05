#!/usr/bin/env node
// Guard (#869): een chart- of app-release vertelt het cloud team wat het moet toevoegen, wijzigen en opruimen.
// Regel 1: wijzigt een PR helm/nl-portal/values.yaml of values.schema.json, dan heeft de sectie van de chartversie in
// helm/nl-portal/CHANGELOG.md de labels **Toevoegen:**, **Wijzigen:** en **Opruimen:** ("niets" is een geldig antwoord).
// Regel 2: wijzigt een PR een release-notes.md van een app-versie, dan noemt die `requiredChartVersion`.
// Tot chart 1.0.0 waarschuwt de check (exit 0); vanaf 1.0.0, of met UPGRADE_NOTES_STRICT=true, faalt hij (exit 1).
// Principe P-15 (CODING_STANDARDS.md): dit bewaakt dat het cloud team weet wat het moet toevoegen en opruimen.
// Gebruik: `mise run helm:upgrade-notes-check` (bestandenlijst via git diff tegen DOCS_BASE_REF, of op stdin).
import { existsSync, readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const SECTIE_LABELS = ["Toevoegen", "Wijzigen", "Opruimen"];

const VALUES_BESTANDEN = ["helm/nl-portal/values.yaml", "helm/nl-portal/values.schema.json"];
const RELEASE_NOTES = /^site\/development\/release-notes\/.+\/release-notes\.md$/;
const SJABLOON = "site/development/release-notes/template/";
// Een echte versie, dus niet de placeholder `x.y.z` uit het sjabloon.
const REQUIRED_CHART_VERSION = /requiredChartVersion:\s*\d+\.\d+\.\d+/;

/** De tekst onder `## <versie>` tot de volgende `## `-kop, of null als de versie niet voorkomt. */
export function sectieVan(changelog, versie) {
  const kop = `## ${versie}`;
  const regels = changelog.split(/\r?\n/);
  const start = regels.findIndex((regel) => regel.trim() === kop);
  if (start === -1) return null;
  const rest = regels.slice(start + 1);
  const eind = rest.findIndex((regel) => regel.startsWith("## "));
  return (eind === -1 ? rest : rest.slice(0, eind)).join("\n");
}

/** Pure controle; `problemen` is leeg als alles klopt. */
/** Vanaf chart 1.0.0 (eerste productie, ADR 0012) of met de override faalt de check. */
export function isStrikt(chartVersion, override) {
  return override === "true" || Number.parseInt(chartVersion.split(".")[0], 10) >= 1;
}

export function controleer({ files, changelog, chartVersion, releaseNotes }) {
  const problemen = [];

  if (files.some((f) => VALUES_BESTANDEN.includes(f))) {
    const sectie = sectieVan(changelog, chartVersion);
    if (sectie === null) {
      problemen.push(`helm/nl-portal/CHANGELOG.md heeft geen sectie "## ${chartVersion}" voor de gewijzigde values of het schema.`);
    } else {
      const ontbreekt = SECTIE_LABELS.filter((label) => !sectie.includes(`**${label}:**`));
      if (ontbreekt.length > 0) {
        problemen.push(
          `De sectie "## ${chartVersion}" in helm/nl-portal/CHANGELOG.md mist: ${ontbreekt.map((l) => `**${l}:**`).join(", ")} (schrijf "niets" als er niets te doen is).`,
        );
      }
    }
  }

  for (const f of files) {
    if (!RELEASE_NOTES.test(f) || f.startsWith(SJABLOON)) continue;
    if (!REQUIRED_CHART_VERSION.test(releaseNotes[f] ?? "")) {
      problemen.push(`${f} noemt geen "requiredChartVersion: <x.y.z>" (de placeholder uit het sjabloon telt niet): welke chartversie heeft het cloud team minimaal nodig?`);
    }
  }

  return { problemen };
}

function main() {
  const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
  const files = readFileSync(0, "utf8").split(/\r?\n/).filter(Boolean);
  const chartYaml = readFileSync(resolve(root, "helm/nl-portal/Chart.yaml"), "utf8");
  const chartVersion = /^version:\s*"?([^"\s]+)"?\s*$/m.exec(chartYaml)?.[1];
  if (!chartVersion) throw new Error("Geen version in helm/nl-portal/Chart.yaml.");
  const changelog = readFileSync(resolve(root, "helm/nl-portal/CHANGELOG.md"), "utf8");
  const releaseNotes = {};
  for (const f of files.filter((p) => RELEASE_NOTES.test(p) && existsSync(resolve(root, p)))) {
    releaseNotes[f] = readFileSync(resolve(root, f), "utf8");
  }

  const { problemen } = controleer({ files, changelog, chartVersion, releaseNotes });
  if (problemen.length === 0) {
    console.log("De upgrade-notities zijn compleet (of er is niets te controleren).");
    return;
  }
  const strikt = isStrikt(chartVersion, process.env.UPGRADE_NOTES_STRICT);
  for (const p of problemen) console.error(`${strikt ? "Fout" : "Waarschuwing"}: ${p}`);
  if (strikt) process.exit(1);
  console.error("Waarschuwing-modus (tot chart 1.0.0): de build blijft groen. Zet UPGRADE_NOTES_STRICT=true om te laten falen.");
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) main();
