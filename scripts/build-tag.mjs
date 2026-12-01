#!/usr/bin/env node
// Print de onveranderlijke build-tag <versie>-<sha> (ADR 0019, besluit 2). Gebruik:
//   node scripts/build-tag.mjs <versie> <commit-sha>
// De versie komt uit de tags (`node scripts/versie-uit-tags.mjs volgende`, #608). De sha wordt 12 tekens; bestaat dat prefix enkel uit cijfers,
// dan wordt het verlengd tot er een letter in staat, zodat de tag altijd een geldige semver-prerelease is (geen voorloopnul in een
// numerieke identifier).

const SHA_LENGTH = 12;

export function buildTag(versie, sha) {
  const version = versie.trim(); // x.y.z
  if (!/^\d+\.\d+\.\d+$/.test(version)) {
    throw new Error(`Versie "${version}" is geen x.y.z.`);
  }
  const full = sha.trim().toLowerCase();
  if (!/^[0-9a-f]{40}$/.test(full)) {
    throw new Error(`Commit-sha "${sha}" is geen volledige sha van 40 hexadecimale tekens.`);
  }
  let length = SHA_LENGTH;
  while (/^\d+$/.test(full.slice(0, length)) && length < full.length) length++;
  return `${version}-${full.slice(0, length)}`;
}

if (process.argv[1]?.endsWith("build-tag.mjs")) {
  const [versie, sha] = process.argv.slice(2);
  if (!versie || !sha) {
    console.error("Gebruik: node scripts/build-tag.mjs <versie> <commit-sha>");
    process.exit(1);
  }
  try {
    process.stdout.write(`${buildTag(versie, sha)}\n`);
  } catch (e) {
    console.error(e.message);
    process.exit(1);
  }
}
