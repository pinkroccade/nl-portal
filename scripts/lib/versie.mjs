// De versie komt uit de tags (ADR 0019, besluit 5): de volgende versie volgt uit de Conventional Commits sinds de vorige tag.
// Pure logica, geen git of bestandstoegang; zie scripts/versie-uit-tags.mjs voor de git-kant.
import { applyBump, nextBump } from "./changelog.mjs";

const VERSIE_TAG = /^\d+\.\d+\.\d+$/;

export function vergelijkSemver(a, b) {
  const pa = a.split(".").map(Number);
  const pb = b.split(".").map(Number);
  for (let i = 0; i < 3; i++) {
    if (pa[i] !== pb[i]) return pa[i] - pb[i];
  }
  return 0;
}

// Alleen tags van de vorm x.y.z tellen mee (geen v-prefix, geen prerelease, geen chart-tags).
export function hoogsteVersieTag(tags) {
  const versies = tags.map((t) => t.trim()).filter((t) => VERSIE_TAG.test(t));
  return versies.length === 0 ? null : versies.sort(vergelijkSemver).at(-1);
}

// Zonder commits die een release rechtvaardigen is de bump "none"; de versie is dan de volgende patch, zodat een build toch een
// geldige kandidaat-versie heeft. Er geldt zuivere SemVer, ook onder major 0 (ADR 0036); de changelog toont een breaking change
// los daarvan altijd als breaking (zie categorize in changelog.mjs).
export function volgendeVersie(vorigeTag, commits) {
  const vorige = vorigeTag ?? "0.0.0";
  const bump = nextBump(commits);
  if (bump === "none") return { bump, versie: applyBump(vorige, "patch") };
  return { bump, versie: applyBump(vorige, bump) };
}
