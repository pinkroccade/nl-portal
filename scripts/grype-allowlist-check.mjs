#!/usr/bin/env node
// Toetst een grype-allowlist (elk item onder `ignore:`) aan de afspraak in site/development/workflows/security.md, sectie "Een bevinding
// accepteren" (de afspraak staat daar op één plek): reden, geldige vervaldatum, nog niet verstreken. Grype kent zelf geen vervaldatum.
// Gebruik: node scripts/grype-allowlist-check.mjs <allowlist.yaml>...

import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { fileURLToPath } from "node:url";

const ITEM = /^(\s*)-\s+\S/;
const VULNERABILITY = /^\s*(?:-\s+)?vulnerability:\s*(\S+)/;
const COMMENTAAR = /^\s*#\s?(.*)$/;
const REDEN = /^Reden:\s*\S/;
const VERVALT = /^Vervalt:\s*(\d{4})-(\d{2})-(\d{2})\s*$/;

function echteDatum(jaar, maand, dag) {
  const datum = new Date(Date.UTC(jaar, maand - 1, dag));
  return datum.getUTCFullYear() === jaar && datum.getUTCMonth() === maand - 1 && datum.getUTCDate() === dag ? datum : undefined;
}

// Splitst de lijst onder `ignore:` in items, ongeacht met welke sleutel een item begint (`vulnerability`, `package`, `fix-state`, ...).
// Een item is een lijstregel op de inspringing van het eerste item; diepere lijsten horen bij het item.
function items(tekst) {
  const gevonden = [];
  let inIgnore = false;
  let inspringing;
  let blok = [];
  const regels = tekst.replace(/\r\n/g, "\n").split("\n");
  regels.forEach((regel, i) => {
    if (/^ignore:/.test(regel)) {
      inIgnore = true;
      blok = [];
      return;
    }
    if (/^\S/.test(regel) && !COMMENTAAR.test(regel)) inIgnore = false;
    if (!inIgnore) return;
    const commentaar = COMMENTAAR.exec(regel);
    if (commentaar) {
      blok.push(commentaar[1].trim());
      return;
    }
    const item = ITEM.exec(regel);
    if (item && (inspringing === undefined || item[1].length === inspringing)) {
      inspringing = item[1].length;
      gevonden.push({ regel: i + 1, blok, id: undefined, tekst: [regel] });
    } else if (gevonden.length > 0 && regel.trim() !== "") {
      gevonden[gevonden.length - 1].tekst.push(regel);
    }
    // Elke niet-commentaarregel sluit het blok: een reden hoort bij precies één uitzondering.
    blok = [];
  });
  for (const item of gevonden) {
    item.id = item.tekst.map((r) => VULNERABILITY.exec(r)).find(Boolean)?.[1] ?? `item op regel ${item.regel}`;
  }
  return gevonden;
}

export function controleerAllowlist(tekst, vandaag = new Date()) {
  const fouten = [];
  const dag = Date.UTC(vandaag.getUTCFullYear(), vandaag.getUTCMonth(), vandaag.getUTCDate());
  for (const { id, blok } of items(tekst)) {
    if (!blok.some((r) => REDEN.test(r))) fouten.push(`${id}: geen reden (regel "# Reden: ...") boven de uitzondering`);
    const vervalt = blok.map((r) => VERVALT.exec(r)).find(Boolean);
    const datum = vervalt && echteDatum(Number(vervalt[1]), Number(vervalt[2]), Number(vervalt[3]));
    if (!datum) fouten.push(`${id}: geen geldige vervaldatum (regel "# Vervalt: JJJJ-MM-DD") boven de uitzondering`);
    else if (datum.getTime() < dag) fouten.push(`${id}: uitzondering verlopen op ${vervalt[0].replace("Vervalt: ", "")}; herzie of verwijder hem`);
  }
  return fouten;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const bestanden = process.argv.slice(2);
  if (bestanden.length === 0) {
    console.error("Gebruik: node scripts/grype-allowlist-check.mjs <allowlist.yaml>...");
    process.exit(2);
  }
  let fout = false;
  for (const bestand of bestanden) {
    for (const melding of controleerAllowlist(readFileSync(bestand, "utf8"))) {
      console.error(`${bestand}: ${melding}`);
      fout = true;
    }
  }
  if (fout) process.exit(1);
  console.log(`Allowlist in orde: ${bestanden.join(", ")}`);
}
