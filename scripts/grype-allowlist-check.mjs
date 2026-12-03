#!/usr/bin/env node
// Toetst een grype-allowlist (elk item onder `ignore:`) aan de afspraak in site/development/workflows/security.md, sectie "Een bevinding
// accepteren" (de afspraak staat daar op één plek): een package-sectie (een uitzondering geldt voor één pakket, niet voor een hele
// kwetsbaarheid), reden, geldige vervaldatum, nog niet verstreken en niet verder weg dan MAX_DAGEN. Grype kent zelf geen vervaldatum.
// Gebruik: node scripts/grype-allowlist-check.mjs [--waarschuw=<dagen>] <allowlist.yaml>...
//   --waarschuw=<dagen>: meldt (als ::warning:: en op stderr) uitzonderingen die binnen dat aantal dagen verlopen; faalt daar niet op.
//   periodic-maintenance.yml gebruikt dit om een verloop te signaleren vóór de eerstvolgende build erop stukloopt.

import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { fileURLToPath } from "node:url";

const ITEM = /^(\s*)-\s+\S/;
const VULNERABILITY = /^\s*(?:-\s+)?vulnerability:\s*(\S+)/;
const COMMENTAAR = /^\s*#\s?(.*)$/;
const REDEN = /^Reden:\s*\S/;
const VERVALT = /^Vervalt:\s*(\d{4})-(\d{2})-(\d{2})\s*$/;
const PACKAGE = /^\s*(?:-\s+)?package:/;
const DAG_MS = 24 * 60 * 60 * 1000;

// Langste toegestane termijn tussen nu en de vervaldatum: een uitzondering is een tijdelijk besluit en wordt periodiek herzien.
export const MAX_DAGEN = 90;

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

function vandaagInMs(vandaag) {
  return Date.UTC(vandaag.getUTCFullYear(), vandaag.getUTCMonth(), vandaag.getUTCDate());
}

export function controleerAllowlist(tekst, vandaag = new Date()) {
  const fouten = [];
  const dag = vandaagInMs(vandaag);
  for (const { id, blok, tekst: itemTekst } of items(tekst)) {
    if (!itemTekst.some((r) => PACKAGE.test(r))) fouten.push(`${id}: geen package-sectie (name, en bij voorkeur version): een uitzondering geldt voor één pakket`);
    if (!blok.some((r) => REDEN.test(r))) fouten.push(`${id}: geen reden (regel "# Reden: ...") boven de uitzondering`);
    const vervalt = blok.map((r) => VERVALT.exec(r)).find(Boolean);
    const datum = vervalt && echteDatum(Number(vervalt[1]), Number(vervalt[2]), Number(vervalt[3]));
    if (!datum) fouten.push(`${id}: geen geldige vervaldatum (regel "# Vervalt: JJJJ-MM-DD") boven de uitzondering`);
    else if (datum.getTime() < dag) fouten.push(`${id}: uitzondering verlopen op ${vervalt[0].replace("Vervalt: ", "")}; herzie of verwijder hem`);
    else if (datum.getTime() - dag > MAX_DAGEN * DAG_MS) {
      fouten.push(`${id}: vervaldatum ${vervalt[0].replace("Vervalt: ", "")} ligt meer dan ${MAX_DAGEN} dagen vooruit; kies een kortere termijn`);
    }
  }
  return fouten;
}

// Uitzonderingen die binnen `dagen` dagen verlopen (en nog niet verlopen zijn), voor een vroege waarschuwing.
export function bijnaVerlopen(tekst, dagen, vandaag = new Date()) {
  const dag = vandaagInMs(vandaag);
  const gevonden = [];
  for (const { id, blok } of items(tekst)) {
    const vervalt = blok.map((r) => VERVALT.exec(r)).find(Boolean);
    const datum = vervalt && echteDatum(Number(vervalt[1]), Number(vervalt[2]), Number(vervalt[3]));
    if (datum && datum.getTime() >= dag && datum.getTime() - dag <= dagen * DAG_MS) {
      const nog = Math.round((datum.getTime() - dag) / DAG_MS);
      gevonden.push(`${id}: uitzondering verloopt op ${vervalt[0].replace("Vervalt: ", "")} (nog ${nog} dagen); herzie of verwijder hem`);
    }
  }
  return gevonden;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const argumenten = process.argv.slice(2);
  const waarschuw = argumenten.find((a) => a.startsWith("--waarschuw="));
  const bestanden = argumenten.filter((a) => !a.startsWith("--"));
  const waarschuwDagen = waarschuw ? Number(waarschuw.slice("--waarschuw=".length)) : undefined;
  if (bestanden.length === 0 || (waarschuw && !(waarschuwDagen > 0))) {
    console.error("Gebruik: node scripts/grype-allowlist-check.mjs [--waarschuw=<dagen>] <allowlist.yaml>...");
    process.exit(2);
  }
  let fout = false;
  for (const bestand of bestanden) {
    const tekst = readFileSync(bestand, "utf8");
    for (const melding of controleerAllowlist(tekst)) {
      console.error(`${bestand}: ${melding}`);
      fout = true;
    }
    if (waarschuwDagen) {
      for (const melding of bijnaVerlopen(tekst, waarschuwDagen)) {
        console.error(`${bestand}: ${melding}`);
        console.log(`::warning file=${bestand}::${melding}`);
      }
    }
  }
  if (fout) process.exit(1);
  console.log(`Allowlist in orde: ${bestanden.join(", ")}`);
}
