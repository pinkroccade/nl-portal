#!/usr/bin/env node
// Genereert de flagtabel in site/hosting-en-configuratie/feature-flags.md uit de metadata in het meegeleverde flagbestand
// (backend/core/src/main/resources/feature-flags/default.flagd.json; #669, ADR 0020). Wijzig het flagbestand, niet de tabel.
// Gebruik: `node scripts/generate-flag-docs.mjs` (mise run docs:flags); de scripts-test (`mise run scripts:test`, ook in CI) faalt als de tabel niet actueel is.
import { readFileSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { MEEGELEVERD } from "./check-flag-files.mjs";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
export const DOC = join(ROOT, "site", "hosting-en-configuratie", "feature-flags.md");
export const START = "<!-- flags:start (gegenereerd uit default.flagd.json via `mise run docs:flags`; wijzig het flagbestand, niet dit blok) -->";
export const EINDE = "<!-- flags:einde -->";

const cel = (tekst) => String(tekst ?? "").replace(/\|/g, "\\|").replace(/\r?\n/g, " ");

/** De standaardwaarde van een flag in woorden: een booleaanse flag is aan of uit, anders de variantnaam. */
function standaard(flag) {
  const waarde = flag.variants?.[flag.defaultVariant];
  return typeof waarde === "boolean" ? (waarde ? "aan" : "uit") : String(flag.defaultVariant);
}

/** De Markdown-tabel van alle flags in [bestand], op sleutel gesorteerd. */
export function renderFlagTabel(bestand) {
  const rijen = Object.entries(bestand.flags)
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([sleutel, flag]) => {
      const m = flag.metadata ?? {};
      return `| \`${sleutel}\` | ${cel(m.type)} | ${standaard(flag)} | ${cel(m.owner)} | ${cel(m.expires ?? "nooit")} | ${cel(m.description)} |`;
    });
  return ["| Flag | Type | Standaard | Eigenaar | Vervalt | Beschrijving |", "|---|---|---|---|---|---|", ...rijen].join("\n");
}

/** Vervangt in [doc] wat tussen de markeringen staat door [blok]. */
export function vervangBlok(doc, blok) {
  const van = doc.indexOf(START);
  const tot = doc.indexOf(EINDE);
  if (van < 0 || tot < van) throw new Error(`${DOC}: de markeringen ${START} en ${EINDE} ontbreken`);
  const eol = doc.includes("\r\n") ? "\r\n" : "\n";
  return `${doc.slice(0, van + START.length)}${eol}${blok.replace(/\r?\n/g, eol)}${eol}${doc.slice(tot)}`;
}

function main() {
  const doc = readFileSync(DOC, "utf8");
  const nieuw = vervangBlok(doc, renderFlagTabel(JSON.parse(readFileSync(MEEGELEVERD, "utf8"))));
  if (nieuw !== doc) writeFileSync(DOC, nieuw);
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) main();
