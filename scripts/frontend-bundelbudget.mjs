#!/usr/bin/env node
// Bundelbudget per frontendpackage (#710, P-07). Meet de gzip-grootte van alle .js- en .css-bestanden in
// de buildmap van elk package en vergelijkt die met frontend/bundelbudget.json. Faalt bij een
// overschrijding, met een melding die zegt welk package, hoeveel en wat de uitweg is.
// Eerst bouwen (`mise run frontend:build`); `mise run frontend:bundelbudget` doet dat zelf.
// Usage: node scripts/frontend-bundelbudget.mjs [--root <repo-root>]

import { readdirSync, readFileSync, existsSync } from "node:fs";
import { join, relative, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { gzipSync } from "node:zlib";

const KB = 1024;
const kb = (bytes) => `${(bytes / KB).toFixed(1)} kB`;

function bestanden(dir) {
  return readdirSync(dir, { withFileTypes: true, recursive: true })
    .filter((e) => e.isFile() && /\.(js|css)$/.test(e.name) && !e.name.endsWith(".d.ts"))
    .map((e) => join(e.parentPath, e.name));
}

export function meetPackage(dir) {
  const gevonden = bestanden(dir);
  const gzipBytes = gevonden.reduce((som, pad) => som + gzipSync(readFileSync(pad), { level: 9 }).length, 0);
  return { gzipBytes, bestanden: gevonden.map((pad) => relative(dir, pad).split("\\").join("/")) };
}

export function beoordeel(metingen, budgetten) {
  const regels = [];
  for (const [naam, { gzipBytes, bestanden: gemeten }] of Object.entries(metingen)) {
    if (gemeten && gemeten.length === 0) {
      regels.push(
        `Package ${naam} heeft geen .js- of .css-bestanden in de buildmap: een lege build is geen 0 kB. Bouw eerst opnieuw (mise run frontend:build).`,
      );
      continue;
    }
    const budget = budgetten[naam];
    if (!budget) {
      regels.push(`Package ${naam} (${kb(gzipBytes)} gzip) heeft geen budget: voeg het toe aan frontend/bundelbudget.json.`);
      continue;
    }
    const max = budget.maxGzipKb * KB;
    if (gzipBytes > max) {
      regels.push(
        `Bundelbudget overschreden: ${naam} is ${kb(gzipBytes)} gzip, budget ${kb(max)} ` +
          `(+${kb(gzipBytes - max)}, ${(((gzipBytes - max) / max) * 100).toFixed(1)}%). ` +
          "Haal de toename weg (een nieuwe runtime-dependency is de gebruikelijke oorzaak) of verhoog " +
          "maxGzipKb in frontend/bundelbudget.json en leg in de PR uit waarom. Let op: een library meet alleen eigen code, want " +
          "haar dependencies zijn geëxternaliseerd en zitten in de bundel van app; een groei van een library door een nieuwe " +
          "externe dependency toont zich dus pas in het budget van app.",
      );
    }
  }
  for (const [naam, budget] of Object.entries(budgetten)) {
    if (!budget.uitgezonderd && !metingen[naam]) regels.push(`Budget voor ${naam} in frontend/bundelbudget.json, maar het package is niet gemeten.`);
  }
  return { ok: regels.length === 0, regels };
}

// De packages in frontend/packages met een package.json. Elk daarvan hoort een budgetregel te hebben
// (of een gemotiveerde "uitgezonderd"), anders valt een nieuw package buiten de bewaking.
export function workspacePackages(frontend) {
  const dir = join(frontend, "packages");
  if (!existsSync(dir)) return [];
  return readdirSync(dir, { withFileTypes: true })
    .filter((e) => e.isDirectory() && existsSync(join(dir, e.name, "package.json")))
    .map((e) => e.name);
}

export function beoordeelDekking(workspace, budgetten) {
  return workspace
    .filter((naam) => !budgetten[naam])
    .map((naam) => `Package ${naam} heeft geen budget: voeg het toe aan frontend/bundelbudget.json (maxGzipKb), of leg met "uitgezonderd" vast waarom het geen bundel heeft.`);
}

function main() {
  const rootArg = process.argv.indexOf("--root");
  const root = rootArg > -1 ? resolve(process.argv[rootArg + 1]) : resolve(fileURLToPath(import.meta.url), "../..");
  const frontend = join(root, "frontend");
  const { packages } = JSON.parse(readFileSync(join(frontend, "bundelbudget.json"), "utf8"));

  const dekking = beoordeelDekking(workspacePackages(frontend), packages);
  if (dekking.length > 0) {
    console.error(dekking.join("\n"));
    process.exit(1);
  }

  const metingen = {};
  for (const [naam, { dir, uitgezonderd }] of Object.entries(packages)) {
    if (uitgezonderd) continue;
    const pad = join(frontend, dir);
    if (!existsSync(pad)) {
      console.error(`${pad} bestaat niet: draai eerst mise run frontend:build.`);
      process.exit(1);
    }
    metingen[naam] = meetPackage(pad);
  }

  for (const [naam, { gzipBytes }] of Object.entries(metingen)) {
    console.log(`${naam.padEnd(16)} ${kb(gzipBytes).padStart(10)} gzip   budget ${kb(packages[naam].maxGzipKb * KB)}`);
  }
  const { ok, regels } = beoordeel(metingen, packages);
  if (!ok) {
    console.error(regels.join("\n"));
    process.exit(1);
  }
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) main();
