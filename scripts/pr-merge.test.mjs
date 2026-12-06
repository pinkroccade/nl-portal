import { test } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { chmodSync, existsSync, mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { delimiter, join } from "node:path";
import { fileURLToPath } from "node:url";
import { shellPad } from "./lib/shell.mjs";

const SCRIPT = fileURLToPath(new URL("../mise-tasks/pr/merge", import.meta.url));

// Een nep-gh: antwoordt per soort aanroep en logt elke aanroep, zodat de test kan tellen wat het script deed.
function run({ staten, queueAan = false, inQueue = false, enqueue = "ok", status = "CLEAN" }) {
  const dir = mkdtempSync(join(tmpdir(), "pr-merge-"));
  const teller = join(dir, "teller");
  const log = join(dir, "log");
  const gh = `#!/usr/bin/env bash
echo "$*" >> "${log}"
case "$*" in
  "repo view --json owner"*) echo pinkroccade ;;
  "repo view --json name"*) echo nl-portal ;;
  "pr view"*baseRefName*) echo main ;;
  "pr view"*"--json id"*) echo PR_node ;;
  "pr view"*"--json state"*)
    n=$(cat "${teller}" 2>/dev/null || echo 0); echo $((n+1)) > "${teller}"
    IFS=, read -ra s <<< "${staten.join(",")}"
    i=$n; [ "$i" -ge "\${#s[@]}" ] && i=$((\${#s[@]}-1)); echo "\${s[$i]}" ;;
  "pr view"*statusCheckRollup*"join"*) echo "" ;;
  "pr view"*statusCheckRollup*length*) echo 3 ;;
  "pr view"*mergeStateStatus*) echo ${status} ;;
  "pr view"*autoMergeRequest*) echo false ;;
  "pr merge"*) exit 0 ;;
  "api graphql"*enqueuePullRequest*) if [ "${enqueue}" = ok ]; then exit 0; else echo "GraphQL: niet toegestaan" >&2; exit 1; fi ;;
  "api graphql"*"mergeQueue(branch"*) echo ${queueAan} ;;
  "api graphql"*mergeQueueEntry*) echo ${inQueue} ;;
esac
`;
  writeFileSync(join(dir, "gh"), gh);
  chmodSync(join(dir, "gh"), 0o755);
  const r = spawnSync(shellPad("bash"), [SCRIPT, "7"], {
    encoding: "utf8",
    env: { ...process.env, PATH: `${dir}${delimiter}${process.env.PATH}`, PR_POLL_SECONDEN: "0", PR_WACHT_SECONDEN: "30" },
  });
  const regels = existsSync(log) ? readFileSync(log, "utf8").split("\n") : [];
  const telaantal = (begin) => regels.filter((l) => l.includes(begin)).length;
  return { ...r, merges: telaantal("pr merge"), enqueues: telaantal("enqueuePullRequest") };
}

test("zonder queue: squash-merge direct", () => {
  const r = run({ staten: ["OPEN", "MERGED"] });
  assert.equal(r.status, 0, r.stderr);
  assert.match(r.stdout, /is gemerged/);
  assert.deepEqual([r.merges, r.enqueues], [1, 0]);
});

test("met queue: dient in via de queue (niet via gh pr merge) en wacht tot MERGED", () => {
  const r = run({ staten: ["OPEN", "OPEN", "OPEN", "MERGED"], queueAan: true, inQueue: true });
  assert.equal(r.status, 0, r.stderr);
  assert.match(r.stdout, /ingediend/);
  assert.deepEqual([r.merges, r.enqueues], [0, 1]);
});

test("met queue: BEHIND is geen reden om te stoppen", () => {
  const r = run({ staten: ["OPEN", "MERGED"], queueAan: true, inQueue: true, status: "BEHIND" });
  assert.equal(r.status, 0, r.stderr);
  assert.equal(r.enqueues, 1);
});

test("zonder queue: BEHIND stopt", () => {
  const r = run({ staten: ["OPEN"], status: "BEHIND" });
  assert.equal(r.status, 1);
  assert.match(r.stderr, /BEHIND/);
});

test("uit de queue gehaald: faalt met een duidelijke melding", () => {
  const r = run({ staten: ["OPEN"], queueAan: true, inQueue: false });
  assert.equal(r.status, 1);
  assert.match(r.stderr, /niet meer in de merge queue/);
});

test("indienen mislukt: faalt zonder te wachten", () => {
  const r = run({ staten: ["OPEN"], queueAan: true, enqueue: "fail" });
  assert.notEqual(r.status, 0);
  assert.match(r.stderr, /niet toegestaan/);
});
