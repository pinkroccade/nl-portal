#!/usr/bin/env node
// De tag is de bron van de versie (ADR 0019, besluit 5; `version.txt` bestaat niet meer). Gebruik:
//   node scripts/versie-uit-tags.mjs volgende [--ref REF]
//       JSON { vorigeTag, bump, versie }: de volgende versie uit de Conventional Commits sinds de laatste x.y.z-tag op REF (standaard HEAD).
//   node scripts/versie-uit-tags.mjs changelog <versie> [--ref REF] [--datum JJJJ-MM-DD]
//       De changelog-sectie voor die versie (voor de GitHub Release en CHANGELOG.md), over dezelfde commits.
//   node scripts/versie-uit-tags.mjs changelog-bijwerken <sectie-bestand>
//       Zet die sectie bovenaan CHANGELOG.md; staat de versie er al in, dan verandert er niets (idempotent).
import { readFileSync, writeFileSync, existsSync } from "node:fs";
import { categorize, insertSection, renderSection } from "./lib/changelog.mjs";
import { commitsSinds, vorigeTag } from "./lib/git-versie.mjs";
import { volgendeVersie } from "./lib/versie.mjs";

const SEMVER = /^\d+\.\d+\.\d+$/;

function optie(argv, naam) {
  const i = argv.indexOf(naam);
  return i === -1 ? null : (argv[i + 1] ?? null);
}

function main(argv) {
  const [opdracht, ...rest] = argv;
  const ref = optie(rest, "--ref") ?? "HEAD";

  if (opdracht === "volgende") {
    const tag = vorigeTag(ref);
    const { bump, versie } = volgendeVersie(tag, commitsSinds(tag, ref));
    process.stdout.write(`${JSON.stringify({ vorigeTag: tag, bump, versie })}\n`);
    return;
  }

  if (opdracht === "changelog") {
    const versie = rest[0];
    if (!versie || !SEMVER.test(versie)) throw new Error(`"${versie ?? ""}" is geen geldige versie (verwacht X.Y.Z).`);
    const datum = optie(rest, "--datum") ?? new Date().toISOString().slice(0, 10);
    const commits = commitsSinds(vorigeTag(ref, versie), ref);
    process.stdout.write(renderSection(versie, datum, categorize(commits)));
    return;
  }

  if (opdracht === "changelog-bijwerken") {
    const sectieBestand = rest[0];
    if (!sectieBestand) throw new Error("Gebruik: changelog-bijwerken <sectie-bestand>");
    const sectie = readFileSync(sectieBestand, "utf8");
    const kop = sectie.split("\n", 1)[0];
    const bestaand = existsSync("CHANGELOG.md") ? readFileSync("CHANGELOG.md", "utf8") : null;
    if (bestaand?.includes(`${kop.split(" - ")[0]}`)) return;
    writeFileSync("CHANGELOG.md", insertSection(bestaand, sectie));
    return;
  }

  throw new Error("Gebruik: versie-uit-tags.mjs volgende | changelog <versie> | changelog-bijwerken <sectie-bestand>");
}

try {
  main(process.argv.slice(2));
} catch (e) {
  console.error(e.message);
  process.exit(1);
}
