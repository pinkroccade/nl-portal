// Integratietest voor scripts/versie-uit-tags.mjs tegen een scratch-git-repo (nooit de nl-portal-checkout zelf).
import { test } from "node:test";
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { mkdtempSync, readFileSync, writeFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const SCRIPT = fileURLToPath(new URL("./versie-uit-tags.mjs", import.meta.url));

function git(cwd, args) {
  return execFileSync("git", args, { cwd, encoding: "utf8" }).trim();
}

function commit(cwd, bestand, bericht) {
  writeFileSync(join(cwd, bestand), bestand);
  git(cwd, ["add", bestand]);
  git(cwd, ["commit", "-m", bericht]);
}

function initRepo({ tag } = {}) {
  const dir = mkdtempSync(join(tmpdir(), "versie-uit-tags-"));
  git(dir, ["init", "--quiet", "-b", "main"]);
  git(dir, ["config", "user.email", "test@example.com"]);
  git(dir, ["config", "user.name", "Test"]);
  git(dir, ["config", "commit.gpgsign", "false"]);
  git(dir, ["config", "tag.gpgsign", "false"]);
  commit(dir, "init.txt", "chore: init");
  if (tag) git(dir, ["tag", tag]);
  return dir;
}

function run(cwd, args) {
  return execFileSync(process.execPath, [SCRIPT, ...args], { cwd, encoding: "utf8", stdio: "pipe" });
}

function metRepo(opties, fn) {
  const dir = initRepo(opties);
  try {
    return fn(dir);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}

test("volgende: versie uit de commits sinds de laatste tag", () =>
  metRepo({ tag: "1.0.0" }, (dir) => {
    commit(dir, "a.txt", "feat(x): nieuw ding");
    commit(dir, "b.txt", "fix(y): repareer ding");
    assert.deepEqual(JSON.parse(run(dir, ["volgende"])), { vorigeTag: "1.0.0", bump: "minor", versie: "1.1.0" });
  }));

test("volgende: zonder tag telt het vanaf 0.0.0 over de hele historie", () =>
  metRepo({}, (dir) => {
    commit(dir, "a.txt", "feat(x): nieuw ding");
    assert.deepEqual(JSON.parse(run(dir, ["volgende"])), { vorigeTag: null, bump: "minor", versie: "0.1.0" });
  }));

test("volgende: bij een 0.x-tag geeft een breaking change een major en toont de changelog hem als breaking", () =>
  metRepo({ tag: "0.1.1" }, (dir) => {
    commit(dir, "a.txt", "feat(x): nieuw ding");
    commit(dir, "b.txt", "fix(y)!: verwijder oud gedrag");
    assert.deepEqual(JSON.parse(run(dir, ["volgende"])), { vorigeTag: "0.1.1", bump: "major", versie: "1.0.0" });
    const sectie = run(dir, ["changelog", "1.0.0", "--datum", "2026-12-01"]);
    assert.match(sectie, /^## \[1\.0\.0\] - 2026-12-01/);
    assert.match(sectie, /### ⚠ BREAKING CHANGES\n[^#]*verwijder oud gedrag/);
  }));

test("volgende: bij een 0.x-tag geeft een feat een minor", () =>
  metRepo({ tag: "0.1.1" }, (dir) => {
    commit(dir, "a.txt", "feat(x): nieuw ding");
    assert.deepEqual(JSON.parse(run(dir, ["volgende"])), { vorigeTag: "0.1.1", bump: "minor", versie: "0.2.0" });
  }));

test("changelog: een handmatig gekozen 1.0.0 neemt de commits sinds de laatste 0.x-tag", () =>
  metRepo({ tag: "0.1.1" }, (dir) => {
    commit(dir, "a.txt", "feat(x): nieuw ding");
    assert.match(run(dir, ["changelog", "1.0.0", "--datum", "2026-12-01"]), /^## \[1\.0\.0\][\s\S]*nieuw ding/);
  }));

test("volgende: een tag die niet in de geschiedenis van de ref zit telt niet mee", () =>
  metRepo({ tag: "1.0.0" }, (dir) => {
    git(dir, ["switch", "-q", "-c", "zijtak"]);
    commit(dir, "z.txt", "feat(z): zijtak");
    git(dir, ["tag", "9.0.0"]);
    git(dir, ["switch", "-q", "main"]);
    commit(dir, "a.txt", "fix(x): op main");
    assert.equal(JSON.parse(run(dir, ["volgende"])).versie, "1.0.1");
  }));

test("volgende --ref bepaalt het eindpunt van het commitbereik", () =>
  metRepo({ tag: "1.0.0" }, (dir) => {
    commit(dir, "a.txt", "fix(x): eerste");
    const eerste = git(dir, ["rev-parse", "HEAD"]);
    commit(dir, "b.txt", "feat(x): tweede");
    assert.equal(JSON.parse(run(dir, ["volgende", "--ref", eerste])).versie, "1.0.1");
    assert.equal(JSON.parse(run(dir, ["volgende"])).versie, "1.1.0");
  }));

test("changelog: sectie met alleen de commits sinds de laatste tag tot --ref", () =>
  metRepo({ tag: "1.0.0" }, (dir) => {
    commit(dir, "a.txt", "feat(x): nieuw ding");
    commit(dir, "b.txt", "docs: tekst");
    const sectie = run(dir, ["changelog", "1.1.0", "--datum", "2026-12-01"]);
    assert.match(sectie, /^## \[1\.1\.0\] - 2026-12-01/);
    assert.match(sectie, /nieuw ding/);
    assert.doesNotMatch(sectie, /tekst|init/);
  }));

test("changelog-bijwerken zet de sectie bovenaan CHANGELOG.md en is idempotent", () =>
  metRepo({ tag: "1.0.0" }, (dir) => {
    commit(dir, "a.txt", "feat(x): nieuw ding");
    writeFileSync(join(dir, "sectie.md"), run(dir, ["changelog", "1.1.0", "--datum", "2026-12-01"]));
    run(dir, ["changelog-bijwerken", "sectie.md"]);
    const eerste = readFileSync(join(dir, "CHANGELOG.md"), "utf8");
    assert.match(eerste, /# Changelog[\s\S]*## \[1\.1\.0\]/);
    run(dir, ["changelog-bijwerken", "sectie.md"]);
    assert.equal(readFileSync(join(dir, "CHANGELOG.md"), "utf8"), eerste);
  }));

test("changelog: blijft dezelfde sectie geven nadat de versie zelf al getagd is (herstart van een promotie)", () =>
  metRepo({ tag: "1.0.0" }, (dir) => {
    commit(dir, "a.txt", "feat(x): nieuw ding");
    const voor = run(dir, ["changelog", "1.1.0", "--datum", "2026-12-01"]);
    git(dir, ["tag", "1.1.0"]);
    assert.equal(run(dir, ["changelog", "1.1.0", "--datum", "2026-12-01"]), voor);
  }));
