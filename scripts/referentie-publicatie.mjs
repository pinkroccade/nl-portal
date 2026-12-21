#!/usr/bin/env node
// Publicatie van referentie.json bij de release (#1363, ADR 0039 optie B): de release bevat backend/schema/referentie.json als
// onveranderlijk bestand, zodat de config-viewer het per versie kan ophalen. Dit script bewaakt twee dingen voordat promote.yml
// uploadt: (1) het bestand is byte-gelijk aan het gecommitte bestand op de gepromoveerde commit (het wordt rechtstreeks uit git
// gelezen, niet uit een werkmap), en (2) het bevat alleen de velden van ADR 0038 (versie, velden, enums), dus geen tenantwaarden.
// Gebruik: `node scripts/referentie-publicatie.mjs klaarzetten --ref <commit> --uit <map> [--bestaand <bestand>]`
// (mise run referentie:klaarzetten). Met --bestaand (het al gepubliceerde asset) faalt het script als dat afwijkt: een
// gepubliceerde versie wordt nooit overschreven.
import { execFileSync } from "node:child_process";
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
export const BRON = "backend/schema/referentie.json";
export const BESTANDSNAAM = "referentie.json";

const TOP = ["versie", "velden", "enums"];
const VELD = ["pad", "type", "verplicht", "heeftStandaard", "standaard", "nietErfbaar", "omschrijving"];
const TYPE = ["soort", "element", "sleutel", "waarde", "enum"];
const ENUM = ["naam", "waarden"];
const ENUMWAARDE = ["naam", "omschrijving", "spelling"];

const COMMIT_SHA = /^[0-9a-f]{40}$/;

export const bytesGelijk = (a, b) => Buffer.compare(Buffer.from(a), Buffer.from(b)) === 0;

const onbekend = (obj, toegestaan, pad) =>
  Object.keys(obj)
    .filter((k) => !toegestaan.includes(k))
    .map((k) => `${pad}: onbekende sleutel "${k}" (alleen ${toegestaan.join(", ")} toegestaan; ADR 0038)`);

const object = (x) => x !== null && typeof x === "object" && !Array.isArray(x);

function typeProblemen(type, pad) {
  if (typeof type === "string") return [];
  if (!object(type)) return [`${pad}: type is geen tekst of object`];
  return [
    ...onbekend(type, TYPE, pad),
    ...["element", "sleutel", "waarde"].filter((k) => k in type).flatMap((k) => typeProblemen(type[k], `${pad}.${k}`)),
  ];
}

/** Problemen waarmee het bestand meer dan veldmetadata zou bevatten of van de vorm van ADR 0038 afwijkt; leeg = in orde. */
export function structuurProblemen(ref) {
  if (!object(ref)) return ["referentie.json is geen object"];
  const p = onbekend(ref, TOP, "referentie.json");
  if (typeof ref.versie !== "number") p.push("referentie.json: versie ontbreekt of is geen getal");
  for (const k of ["velden", "enums"]) if (!Array.isArray(ref[k])) p.push(`referentie.json: ${k} ontbreekt of is geen lijst`);
  (Array.isArray(ref.velden) ? ref.velden : []).forEach((v, i) => {
    const pad = `velden[${i}]`;
    if (!object(v)) return p.push(`${pad}: geen object`);
    p.push(...onbekend(v, VELD, pad), ...typeProblemen(v.type, `${pad}.type`));
    // null betekent: de standaard is niet ingesteld. Een verplicht of niet-erfbaar veld heeft nooit een standaard in het artefact (ADR 0038 besluit 2).
    if ("standaard" in v && (v.verplicht === true || v.nietErfbaar === true)) p.push(`${pad}.standaard: een verplicht of niet-erfbaar veld heeft geen standaard in het artefact`);
  });
  (Array.isArray(ref.enums) ? ref.enums : []).forEach((e, i) => {
    const pad = `enums[${i}]`;
    if (!object(e)) return p.push(`${pad}: geen object`);
    p.push(...onbekend(e, ENUM, pad));
    (Array.isArray(e.waarden) ? e.waarden : []).forEach((w, j) => {
      p.push(...(object(w) ? onbekend(w, ENUMWAARDE, `${pad}.waarden[${j}]`) : [`${pad}.waarden[${j}]: geen object`]));
    });
  });
  return p;
}

const fout = (tekst) => {
  console.error(`::error::${tekst}`);
  process.exit(1);
};

function klaarzetten(args) {
  const optie = (naam) => (args.includes(naam) ? args[args.indexOf(naam) + 1] : undefined);
  const ref = optie("--ref");
  const uit = optie("--uit");
  const bestaand = optie("--bestaand");
  if (!ref || !uit) fout("Gebruik: klaarzetten --ref <commit> --uit <map> [--bestaand <bestand>]");
  if (!COMMIT_SHA.test(ref)) fout("--ref moet een volledige commit-sha van 40 hexadecimale tekens zijn (geen branch, tag of optie).");
  let blob;
  try {
    blob = execFileSync("git", ["show", `${ref}:${BRON}`], { cwd: ROOT, maxBuffer: 1 << 26, stdio: ["ignore", "pipe", "pipe"] });
  } catch {
    fout(`${BRON} bestaat niet op ${ref}.`);
  }
  let json;
  try {
    json = JSON.parse(blob.toString("utf8"));
  } catch (e) {
    fout(`${BRON} op ${ref} is geen geldige JSON: ${e.message}`);
  }
  const problemen = structuurProblemen(json);
  if (problemen.length) fout(`${BRON} op ${ref} bevat meer dan de velden van ADR 0038:\n${problemen.join("\n")}`);
  if (bestaand) {
    if (!bytesGelijk(readFileSync(bestaand), blob)) fout(`Het gepubliceerde ${BESTANDSNAAM} wijkt af van ${BRON} op ${ref}; een gepubliceerde versie wordt nooit overschreven.`);
    console.log(`Het gepubliceerde ${BESTANDSNAAM} is gelijk aan ${BRON} op ${ref}; niets te uploaden.`);
    return;
  }
  mkdirSync(uit, { recursive: true });
  writeFileSync(join(uit, BESTANDSNAAM), blob);
  console.log(`${BESTANDSNAAM} klaargezet in ${uit} (${blob.length} bytes, uit ${ref}).`);
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const [opdracht, ...args] = process.argv.slice(2);
  if (opdracht === "klaarzetten") klaarzetten(args);
  else fout("Onbekende opdracht; gebruik: klaarzetten");
}
