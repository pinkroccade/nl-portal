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
// geldige kandidaat-versie heeft.
export function volgendeVersie(vorigeTag, commits) {
  const bump = nextBump(commits);
  const versie = applyBump(vorigeTag ?? "0.0.0", bump === "none" ? "patch" : bump);
  return { bump, versie };
}
