import { test } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { chmodSync, existsSync, mkdirSync, mkdtempSync, rmSync, symlinkSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { shellPad } from "./lib/shell.mjs";

const SESSIE = fileURLToPath(new URL("../mise-tasks/sessie/opruimen", import.meta.url));
const WORKTREE = fileURLToPath(new URL("../mise-tasks/worktree/opruimen", import.meta.url));
const BASH = shellPad("bash");

// Deze tests draaien bash-scripten. Bepaal eenmalig of die shell op deze machine werkt: onder Windows zonder
// WSL-distributie komt `bash` uit System32 en faalt elke aanroep (#1050). Werkt bash niet, dan slaan we de tests
// over in plaats van ze rood te melden.
const BASH_ONBRUIKBAAR = (() => {
  const r = spawnSync(BASH, ["-c", "true"]);
  return Boolean(r.error) || r.status !== 0;
})();
const OVERSLAAN = { skip: BASH_ONBRUIKBAAR && "bash werkt niet op deze machine" };

function git(cwd, ...args) {
  const r = spawnSync("git", args, { cwd, encoding: "utf8" });
  if (r.status !== 0) throw new Error(`git ${args.join(" ")}: ${r.stderr}`);
  return r.stdout.trim();
}

// Een repo met een origin en een worktree per branch; elke PR geldt als gemerged. De nep-mise draait de echte
// worktree:opruimen, behalve voor een map in `faalt`, zodat een mislukte verwijdering na te bootsen is.
function opzet(branches, { faalt = [] } = {}) {
  const dir = mkdtempSync(join(tmpdir(), "sessie-opruimen-"));
  const origin = join(dir, "origin.git");
  const hoofd = join(dir, "hoofd");
  git(dir, "init", "--bare", "-b", "main", origin);
  git(dir, "clone", "-q", origin, hoofd);
  git(hoofd, "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "--allow-empty", "-m", "start");
  git(hoofd, "push", "-q", "origin", "main");
  const paden = {};
  for (const b of branches) {
    paden[b] = join(dir, b);
    git(hoofd, "worktree", "add", "-q", "-b", b, paden[b], "origin/main");
  }
  const bin = join(dir, "bin");
  mkdirSync(bin);
  writeFileSync(join(bin, "gh"), `#!/usr/bin/env bash\ncase "$*" in *length*) echo 1 ;; *) echo MERGED ;; esac\n`);
  writeFileSync(
    join(bin, "mise"),
    `#!/usr/bin/env bash
[ "$1 $2" = "run worktree:opruimen" ] || exit 2
case " ${faalt.join(" ")} " in *" $(basename "$3") "*) echo "EPERM op $3" >&2; exit 1 ;; esac
exec bash "${WORKTREE.replaceAll("\\", "/")}" "$3"
`,
  );
  chmodSync(join(bin, "gh"), 0o755);
  chmodSync(join(bin, "mise"), 0o755);
  const draai = (...args) =>
    spawnSync(BASH, [SESSIE, ...args], {
      cwd: hoofd,
      encoding: "utf8",
      env: { ...process.env, PATH: `${bin}${process.platform === "win32" ? ";" : ":"}${process.env.PATH}` },
    });
  return { hoofd, paden, draai, worktrees: () => git(hoofd, "worktree", "list", "--porcelain") };
}

test("een worktree waarvan de map weg is, wordt afgemeld en de rest gaat door", OVERSLAAN, () => {
  const { paden, draai, worktrees } = opzet(["fix/weg-1", "fix/blijft-2"]);
  rmSync(paden["fix/weg-1"], { recursive: true, force: true });

  const r = draai("--ja");

  assert.equal(r.status, 0, r.stdout + r.stderr);
  assert.doesNotMatch(worktrees(), /fix\/weg-1/);
  assert.doesNotMatch(worktrees(), /fix\/blijft-2/);
  assert.equal(existsSync(paden["fix/blijft-2"]), false);
});

test("een vergrendelde worktree zonder map blijft staan en komt onder werk zonder PR", OVERSLAAN, () => {
  const { hoofd, paden, draai, worktrees } = opzet(["fix/slot-3"]);
  git(hoofd, "worktree", "lock", "--reason", "claude agent (pid 9820)", paden["fix/slot-3"]);
  rmSync(paden["fix/slot-3"], { recursive: true, force: true });

  const r = draai("--ja");

  assert.equal(r.status, 0, r.stdout + r.stderr);
  assert.match(worktrees(), /fix\/slot-3/);
  assert.match(r.stdout, /Werk zonder PR[\s\S]*fix\/slot-3: .*vergrendeld \(claude agent \(pid 9820\)\)/);
});

test("een mislukte verwijdering stopt de rest niet en wordt aan het eind gemeld", OVERSLAAN, () => {
  const { paden, draai, worktrees } = opzet(["fix/a-faalt-4", "fix/b-gaat-door-5"], { faalt: ["a-faalt-4"] });

  const r = draai("--ja");

  assert.equal(r.status, 1);
  assert.doesNotMatch(worktrees(), /fix\/b-gaat-door-5/);
  assert.equal(existsSync(paden["fix/b-gaat-door-5"]), false);
  assert.match(r.stdout, /Mislukt[\s\S]*worktree .*a-faalt-4 verwijderen/);
});

// pnpm legt node_modules/<pakket> onder Windows als junction aan. Git laat die bij worktree remove staan en geeft
// toch exit 0; de map moet dan alsnog weg, zonder het doel van de junction te raken.
test("worktree:opruimen verwijdert een worktree met een junction helemaal en laat het doel staan", OVERSLAAN, () => {
  const { hoofd, paden } = opzet(["fix/junction-6"]);
  const doel = join(hoofd, "..", "doel");
  mkdirSync(doel);
  writeFileSync(join(doel, "blijft.txt"), "x");
  const nm = join(paden["fix/junction-6"], "frontend", "node_modules");
  mkdirSync(nm, { recursive: true });
  writeFileSync(join(paden["fix/junction-6"], "frontend", ".gitignore"), "*\n");
  symlinkSync(doel, join(nm, "pakket"), "junction");

  const r = spawnSync(BASH, [WORKTREE, paden["fix/junction-6"]], { cwd: hoofd, encoding: "utf8" });

  assert.equal(r.status, 0, r.stdout + r.stderr);
  assert.equal(existsSync(paden["fix/junction-6"]), false, "worktreemap staat er nog");
  assert.equal(existsSync(join(doel, "blijft.txt")), true, "doel van de junction is geraakt");
});
