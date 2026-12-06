#!/usr/bin/env node
// Guard (#630, ADR 0020): een kapot flagbestand mag de rollout niet ongemerkt laten slagen. De provider logt dan alleen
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

/** De door git gevolgde `*.flagd.json`, als absolute paden. */
export function trackedFlagFiles() {
  const uit = execFileSync("git", ["ls-files", "-z", "--", "*.flagd.json"], { cwd: ROOT, encoding: "utf8" });
  return uit.split("\0").filter(Boolean).map((p) => join(ROOT, p));
}

function main() {
  const bestanden = process.argv.length > 2 ? process.argv.slice(2) : trackedFlagFiles();
  let fouten = 0;
  for (const b of bestanden) {
    let problemen;
    try {
      problemen = flagProblemen(JSON.parse(readFileSync(b, "utf8")));
    } catch (e) {
      problemen = [`geen geldige JSON: ${e.message}`];
    }
    for (const p of problemen) console.error(`${b}: ${p}`);
    fouten += problemen.length;
  }
  if (fouten > 0) {
    console.error(`${fouten} probleem(en) in flagbestanden: de provider negeert zo'n flag stilzwijgend (#630).`);
    process.exit(1);
  }
  console.log(`${bestanden.length} flagbestand(en) geldig.`);
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) main();
