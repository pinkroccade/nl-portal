#!/usr/bin/env node
// Vat de duur van een backend-build samen: per Gradle-taak (uit het --profile-rapport) en per testklasse
// (uit de JUnit-XML van de testtaken). Schrijft meting.md en testklassen.csv naast het profielrapport,
// zet de samenvatting op stdout en, in CI, op de jobsamenvatting.
// Gebruik: mise run backend:meting [-- --top=20]   (draai eerst ./gradlew build --profile)
//
// Alle bestandstoegang zit hier; de parseerlogica staat in lib/gradle-meting.mjs.

import { appendFileSync, existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from "node:fs";
import { join, relative, sep } from "node:path";
import { parseJunitXml, parseProfileTaken, renderCsv, renderMarkdown } from "./lib/gradle-meting.mjs";

const top = Number((process.argv.find((a) => a.startsWith("--top=")) ?? "--top=20").slice(6));
const backend = join(import.meta.dirname, "..", "backend");
const profielMap = join(backend, "build", "reports", "profile");
const uitvoerMap = join(backend, "build", "reports", "meting");

function profielBestand() {
  if (!existsSync(profielMap)) return null;
  const html = readdirSync(profielMap).filter((f) => /^profile-.*[.]html$/.test(f)).sort();
  return html.length ? join(profielMap, html[html.length - 1]) : null;
}

// Bron van een testklasse: "<module>:<taak>", afgeleid uit .../<module>/build/test-results/<taak>/TEST-*.xml.
function junitBestanden() {
  const resultaat = [];
  const loop = (map) => {
    for (const e of readdirSync(map, { withFileTypes: true })) {
      if (e.name === "node_modules" || e.name === ".git" || e.name === ".gradle") continue;
      const pad = join(map, e.name);
      if (e.isDirectory()) loop(pad);
      else if (/^TEST-.*[.]xml$/.test(e.name) && pad.includes(`${sep}build${sep}test-results${sep}`)) resultaat.push(pad);
    }
  };
  loop(backend);
  return resultaat;
}

// Aanname: pad is .../<module>/build/test-results/<taak>/TEST-*.xml, dus "build" staat twee niveaus boven de taak.
function bronVan(pad) {
  const delen = relative(backend, pad).split(sep);
  const i = delen.lastIndexOf("build");
  return `${delen.slice(0, i).join(":") || "root"}:${delen[i + 2]}`;
}

const profiel = profielBestand();
if (!profiel) {
  console.error("Geen Gradle-profiel gevonden in backend/build/reports/profile; draai eerst ./gradlew build --profile.");
  process.exit(1);
}
const taken = parseProfileTaken(readFileSync(profiel, "utf8"));
if (taken.length === 0) {
  console.error("Waarschuwing: geen taken uit het Gradle-profiel gelezen; het rapportformaat is mogelijk niet herkend (Gradle-versie?).");
}
const klassen = junitBestanden()
  .map((pad) => parseJunitXml(readFileSync(pad, "utf8"), bronVan(pad)))
  .filter(Boolean);

const markdown = renderMarkdown({ taken, klassen, top });
mkdirSync(uitvoerMap, { recursive: true });
writeFileSync(join(uitvoerMap, "meting.md"), markdown);
writeFileSync(join(uitvoerMap, "testklassen.csv"), renderCsv(klassen));

console.log(markdown);
if (process.env.GITHUB_STEP_SUMMARY) appendFileSync(process.env.GITHUB_STEP_SUMMARY, `${markdown}\n`);
