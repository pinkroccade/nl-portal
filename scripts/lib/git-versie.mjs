// Git-kant van de versie-afleiding: de laatste versietag en de Conventional Commits sinds die tag. Gedeeld door
// versie-uit-tags.mjs en release-cut-rc.mjs; de pure rekenregels staan in versie.mjs en changelog.mjs.
import { execFileSync } from "node:child_process";
import { parseConventionalCommit } from "./changelog.mjs";
import { hoogsteVersieTag, vergelijkSemver } from "./versie.mjs";

const RECORD_SEP = "\x1e";
const FIELD_SEP = "\x1f";

export function git(args) {
  return execFileSync("git", args, { encoding: "utf8" }).trim();
}

export function tryGit(args) {
  try {
    return git(args);
  } catch {
    return null;
  }
}

// --merged beperkt dit tot de lijn die je release: alleen tags die in de geschiedenis van `ref` zitten tellen.
// Met `voor` tellen alleen tags lager dan die versie mee, zodat een al getagde release dezelfde changelog blijft geven.
export function vorigeTag(ref, voor = null) {
  const tags = (tryGit(["tag", "--merged", ref]) ?? "").split("\n");
  return hoogsteVersieTag(voor ? tags.filter((t) => vergelijkSemver(t, voor) < 0) : tags);
}

export function commitsSinds(tag, ref) {
  const range = tag ? `${tag}..${ref}` : ref;
  const raw = git(["log", range, `--pretty=tformat:%H${FIELD_SEP}%s${FIELD_SEP}%b${RECORD_SEP}`]);
  if (!raw) return [];
  return raw
    .split(RECORD_SEP)
    .map((record) => record.trim())
    .filter(Boolean)
    .map((record) => {
      const [hash, subject, body] = record.split(FIELD_SEP);
      return parseConventionalCommit({ hash: hash.slice(0, 7), subject, body: body ?? "" });
    })
    .filter(Boolean);
}
