import { test } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { chmodSync, existsSync, mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const SCRIPT = fileURLToPath(new URL("../mise-tasks/pr/merge", import.meta.url));

// Een nep-gh die per PR-staat antwoordt uit omgevingsvariabelen; `gh pr merge` telt aanroepen in een logbestand.
function run({ staten, queue = "false", merge = "ok" }) {
  const dir = mkdtempSync(join(tmpdir(), "pr-merge-"));
  const teller = join(dir, "teller");
  const log = join(dir, "log");
  const gh = `#!/usr/bin/env bash
echo "$*" >> "${log}"
case "$*" in
  "repo view --json owner"*) echo pinkroccade ;;
  "repo view --json name"*) echo nl-portal ;;
  "pr view"*"--json state"*)
    n=$(cat "${teller}" 2>/dev/null || echo 0); echo $((n+1)) > "${teller}"
    IFS=, read -ra s <<< "${staten.join(",")}"
    i=$n; [ "$i" -ge "\${#s[@]}" ] && i=$((\${#s[@]}-1)); echo "\${s[$i]}" ;;
  "pr view"*statusCheckRollup*"join"*) echo "" ;;
  "pr view"*statusCheckRollup*length*) echo 3 ;;
  "pr view"*mergeStateStatus*) echo CLEAN ;;
  "pr view"*autoMergeRequest*) echo false ;;
  "pr merge"*--squash*) if [ "${merge}" = ok ]; then exit 0; else echo "a merge strategy is required (--merge, --rebase, --squash)" >&2; exit 1; fi ;;
  "pr merge"*) exit 0 ;;
  "api graphql"*) echo ${queue} ;;
esac
`;
  writeFileSync(join(dir, "gh"), gh);
  chmodSync(join(dir, "gh"), 0o755);
  const r = spawnSync("bash", [SCRIPT, "7"], {
    encoding: "utf8",
    env: { ...process.env, PATH: `${dir}:${process.env.PATH}`, PR_POLL_SECONDEN: "0", PR_WACHT_SECONDEN: "30" },
  });
  const regels = existsSync(log) ? readFileSync(log, "utf8").split("\n") : [];
  return { ...r, merges: regels.filter((l) => l.startsWith("pr merge")).length };
}

test("zonder queue: direct gemerged na het indienen", () => {
  const r = run({ staten: ["OPEN", "MERGED"] });
  assert.equal(r.status, 0, r.stderr);
  assert.match(r.stdout, /gemerged/);
  assert.equal(r.merges, 1);
});

test("met queue: blijft wachten tot MERGED, meldt niet te vroeg succes", () => {
  const r = run({ staten: ["OPEN", "OPEN", "OPEN", "MERGED"], queue: "true" });
  assert.equal(r.status, 0, r.stderr);
  assert.match(r.stdout, /ingediend/);
  assert.match(r.stdout, /is gemerged/);
});

test("uit de queue gehaald: faalt met een duidelijke melding", () => {
  const r = run({ staten: ["OPEN"], queue: "false" });
  assert.equal(r.status, 1);
  assert.match(r.stderr, /niet meer in de merge queue/);
});

test("--squash geweigerd: valt terug op merge zonder strategie", () => {
  const r = run({ staten: ["OPEN", "MERGED"], merge: "weiger" });
  assert.equal(r.status, 0, r.stderr);
  assert.equal(r.merges, 2);
});
