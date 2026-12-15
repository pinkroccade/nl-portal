#!/usr/bin/env node
// Guard (#630) en catalogus (#669, ADR 0020 beslissing 2 en 3: eigenaar, type en vervaldatum per flag): een kapot flagbestand mag de rollout niet ongemerkt laten slagen. De provider logt dan alleen
// "Invalid flag configuration" en de flag telt als afwezig. De chart weigert het al bij het renderen (values.schema.json
// plus nl-portal.validate); dit script geeft dezelfde regels aan de flagbestanden die in de repo staan (`*.flagd.json`:
// docker-compose en de defaults in het backend-image). De toegestane states komen uit het chart-schema.
// Gebruik: `node scripts/check-flag-files.mjs [bestand...]` (mise run flags:check); zonder argumenten de gevolgde `*.flagd.json`.
import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");

/** Toegestane waarden van `state`, uit het flagdeel van values.schema.json. */
export function flagStates() {
  const schema = JSON.parse(readFileSync(join(ROOT, "helm", "nl-portal", "values.schema.json"), "utf8"));
  return schema.properties.backend.properties.featureFlags.properties.flags.additionalProperties.properties.state.enum;
}

/** Toegestane sleutels op topniveau en per flag, uit het flagdeel van values.schema.json. */
export function flagKeys() {
  const schema = JSON.parse(readFileSync(join(ROOT, "helm", "nl-portal", "values.schema.json"), "utf8"));
  const ff = schema.properties.backend.properties.featureFlags;
  return { top: Object.keys(ff.properties), flag: Object.keys(ff.properties.flags.additionalProperties.properties) };
}

const isObject = (v) => v !== null && typeof v === "object" && !Array.isArray(v);

/** Problemen (leesbare regels) van een geparsed flagbestand; leeg betekent geldig. */
export function flagProblemen(bestand) {
  if (!isObject(bestand)) return ["het flagbestand moet een JSON-object zijn"];
  if (!isObject(bestand.flags)) return ['het flagbestand mist het object "flags"'];
  const states = flagStates();
  const toegestaan = flagKeys();
  const problemen = [];
  for (const sleutel of Object.keys(bestand)) {
    if (!toegestaan.top.includes(sleutel)) {
      problemen.push(`onbekende sleutel "${sleutel}" op topniveau, kies uit ${toegestaan.top.join(", ")}`);
    }
  }
  for (const [naam, flag] of Object.entries(bestand.flags)) {
    if (!isObject(flag)) {
      problemen.push(`${naam}: een flag moet een object zijn`);
      continue;
    }
    for (const sleutel of Object.keys(flag)) {
      if (!toegestaan.flag.includes(sleutel)) {
        problemen.push(`${naam}: onbekende sleutel "${sleutel}", kies uit ${toegestaan.flag.join(", ")}`);
      }
    }
    if (!states.includes(flag.state)) {
      problemen.push(`${naam}: state ${JSON.stringify(flag.state)} is ongeldig, kies uit ${states.join(", ")}`);
    }
    if (!isObject(flag.variants) || Object.keys(flag.variants).length === 0) {
      problemen.push(`${naam}: variants ontbreekt of is leeg`);
    }
    if (typeof flag.defaultVariant !== "string" || flag.defaultVariant === "") {
      problemen.push(`${naam}: defaultVariant ontbreekt`);
    } else if (isObject(flag.variants) && !(flag.defaultVariant in flag.variants)) {
      problemen.push(
        `${naam}: defaultVariant "${flag.defaultVariant}" staat niet in variants (${Object.keys(flag.variants).sort().join(", ")})`,
      );
    }
  }
  return problemen;
}

/** De typen flag (ADR 0020); release en experiment zijn tijdelijk en hebben een vervaldatum. */
export const FLAG_TYPEN = ["permission", "ops", "release", "experiment"];
const TIJDELIJK = ["release", "experiment"];
const DATUM = /^\d{4}-\d{2}-\d{2}$/;

/**
 * Problemen met de catalogus-metadata (#669, ADR 0020): elke flag heeft `metadata.owner`, `metadata.type` en `metadata.description`;
 * een release- of experiment-flag heeft ook `metadata.expires` (JJJJ-MM-DD) en die datum is niet voorbij. [vandaag] is injecteerbaar voor tests.
 */
export function catalogusProblemen(bestand, vandaag = new Date()) {
  if (!isObject(bestand) || !isObject(bestand.flags)) return [];
  const dag = vandaag.toISOString().slice(0, 10);
  const problemen = [];
  for (const [naam, flag] of Object.entries(bestand.flags)) {
    if (!isObject(flag)) continue;
    if (!isObject(flag.metadata)) {
      problemen.push(`${naam}: metadata ontbreekt (owner, type, description)`);
      continue;
    }
    const m = flag.metadata;
    for (const sleutel of ["owner", "description"]) {
      if (typeof m[sleutel] !== "string" || m[sleutel].trim() === "") problemen.push(`${naam}: metadata.${sleutel} ontbreekt`);
    }
    if (m.type === undefined) {
      problemen.push(`${naam}: metadata.type ontbreekt, kies uit ${FLAG_TYPEN.join(", ")}`);
    } else if (!FLAG_TYPEN.includes(m.type)) {
      problemen.push(`${naam}: metadata.type ${JSON.stringify(m.type)} is ongeldig, kies uit ${FLAG_TYPEN.join(", ")}`);
    }
    if (TIJDELIJK.includes(m.type) && m.expires === undefined) {
      problemen.push(`${naam}: een ${m.type}-flag heeft metadata.expires nodig`);
    } else if (m.expires !== undefined) {
      if (typeof m.expires !== "string" || !DATUM.test(m.expires) || new Date(m.expires).toISOString().slice(0, 10) !== m.expires) {
        problemen.push(`${naam}: metadata.expires ${JSON.stringify(m.expires)} moet de vorm JJJJ-MM-DD hebben`);
      } else if (m.expires < dag) {
        problemen.push(`${naam}: verlopen op ${m.expires}; verwijder de flag of verleng expires bewust`);
      }
    }
  }
  return problemen;
}

/** Het flagbestand dat in het backend-image zit: de bron van waarheid voor de catalogus (#669). */
export const MEEGELEVERD = join(ROOT, "backend", "core", "src", "main", "resources", "feature-flags", "default.flagd.json");

/** De inhoud van de Kotlin-productiebestanden van de backend (git ls-files, dus geen build-uitvoer). */
export function backendBronnen() {
  const uit = execFileSync("git", ["ls-files", "-z", "--", "backend/**/src/main/**/*.kt"], { cwd: ROOT, encoding: "utf8" });
  return uit.split("\0").filter(Boolean).map((p) => readFileSync(join(ROOT, p), "utf8"));
}

/**
 * De flagsleutels die de backendcode kent: `FeatureFlag("<sleutel>"` (zonder $-sjabloon), `frontendFlag("<naam>")` als `ops.frontend.<naam>`
 * en `ModuleFlag(<naam>` als `permission.<naam>.enabled`; een naam die een constante is (`Klasse.NAAM`) volgt uit `const val`.
 */
export function codeFlags(bronnen) {
  const constanten = new Map();
  for (const bron of bronnen) {
    let houder = "";
    for (const m of bron.matchAll(/(?<![:\w])(?:object|class)\s+(\w+)|const val (\w+)(?:\s*:\s*\w+)?\s*=\s*"([^"]*)"/g)) {
      if (m[1]) houder = m[1];
      else constanten.set(`${houder}.${m[2]}`, m[3]);
    }
  }
  const flags = new Set();
  for (const bron of bronnen) {
    for (const m of bron.matchAll(/FeatureFlag\(\s*"([^"$]+)"/g)) flags.add(m[1]);
    for (const m of bron.matchAll(/(?<![\w.])frontendFlag\(\s*"([^"]+)"/g)) flags.add(`ops.frontend.${m[1]}`);
    for (const m of bron.matchAll(/(?<!class )ModuleFlag\(\s*(?:"([^"]+)"|([\w.]+))/g)) {
      const naam = m[1] ?? constanten.get(m[2]);
      if (naam === undefined) throw new Error(`ModuleFlag(${m[2]}: de naam is geen literal of bekende const val`);
      flags.add(`permission.${naam}.enabled`);
    }
  }
  return flags;
}

/** Problemen tussen de flags in de code en die in het meegeleverde flagbestand (de catalogus); leeg betekent gelijk. */
export function codeProblemen(bestand, inCode) {
  const inBestand = new Set(Object.keys(bestand.flags ?? {}));
  const problemen = [];
  for (const f of [...inCode].sort()) {
    if (!inBestand.has(f)) problemen.push(`${f}: de code kent deze flag, maar hij staat niet in het meegeleverde flagbestand (de catalogus)`);
  }
  for (const f of [...inBestand].sort()) {
    if (!inCode.has(f)) problemen.push(`${f}: staat in het meegeleverde flagbestand maar de code heeft er geen code voor; verwijder hem`);
  }
  return problemen;
}

/** Flags in een ander flagbestand (compose, demo, dev) die het meegeleverde bestand niet kent: de code kent ze dan ook niet. */
export function onbekendeFlags(bestand, meegeleverd) {
  const bekend = new Set(Object.keys(meegeleverd.flags ?? {}));
  return Object.keys(bestand.flags ?? {})
    .filter((f) => !bekend.has(f))
    .sort()
    .map((f) => `${f}: staat niet in het meegeleverde flagbestand (de catalogus) en dus ook niet in de code`);
}

/** De door git gevolgde `*.flagd.json`, als absolute paden. */
export function trackedFlagFiles() {
  const uit = execFileSync("git", ["ls-files", "-z", "--", "*.flagd.json"], { cwd: ROOT, encoding: "utf8" });
  return uit.split("\0").filter(Boolean).map((p) => join(ROOT, p));
}

function main() {
  const bestandenOpgegeven = process.argv.length > 2;
  const bestanden = bestandenOpgegeven ? process.argv.slice(2) : trackedFlagFiles();
  const meegeleverd = JSON.parse(readFileSync(MEEGELEVERD, "utf8"));
  let fouten = 0;
  for (const b of bestanden) {
    let problemen;
    try {
      const inhoud = JSON.parse(readFileSync(b, "utf8"));
      problemen = [...flagProblemen(inhoud), ...catalogusProblemen(inhoud)];
      if (!bestandenOpgegeven && resolve(b) !== MEEGELEVERD) problemen.push(...onbekendeFlags(inhoud, meegeleverd));
    } catch (e) {
      problemen = [`geen geldige JSON: ${e.message}`];
    }
    for (const p of problemen) console.error(`${b}: ${p}`);
    fouten += problemen.length;
  }
  if (!bestandenOpgegeven) {
    const p = codeProblemen(meegeleverd, codeFlags(backendBronnen()));
    for (const m of p) console.error(`${MEEGELEVERD}: ${m}`);
    fouten += p.length;
  }
  if (fouten > 0) {
    console.error(`${fouten} probleem(en) in flagbestanden. Een kapotte flag negeert de provider stilzwijgend (#630); de catalogusregels staan in ADR 0020.`);
    process.exit(1);
  }
  console.log(`${bestanden.length} flagbestand(en) geldig.`);
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) main();
