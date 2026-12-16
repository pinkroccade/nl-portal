import { test } from "node:test";
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { bodyGelijkheid, checkCopyrightHeaders, inScope, isVerplaatsing, VERPLAATSING_DREMPEL, voegKopToe } from "./check-copyright-headers.mjs";

const SCRIPT = fileURLToPath(new URL("./check-copyright-headers.mjs", import.meta.url));

const body = (copyright) => `/*
 * Copyright ${copyright}
 *
 * Licensed under EUPL, Version 1.2 (the "License");
 */
package nl.nlportal.x
`;
const RITENSE = body("2015-2026 Den Haag, Ritense, the Netherlands.");
const PINK = body("2026 PinkRoccade Local Government B.V.");
const PINK_BUMPED = body("2026-2027 PinkRoccade Local Government B.V.");
const NO_HEADER = "package nl.nlportal.x\n";

const KT = "backend/core/src/main/kotlin/A.kt";

test("a new source file with the PinkRoccade header passes", () => {
  assert.deepEqual(checkCopyrightHeaders([{ status: "A", path: KT, after: PINK }]), []);
});

test("a new source file with the Ritense header fails and names the file and the expected header", () => {
  const [melding] = checkCopyrightHeaders([{ status: "A", path: KT, after: RITENSE }]);
  assert.match(melding, /backend\/core\/src\/main\/kotlin\/A\.kt/);
  assert.match(melding, /PinkRoccade Local Government B\.V\./);
});

test("a new source file without header fails", () => {
  assert.equal(checkCopyrightHeaders([{ status: "A", path: KT, after: NO_HEADER }]).length, 1);
});

test("a changed file keeps its Ritense header byte for byte", () => {
  const changed = RITENSE.replace("package nl.nlportal.x", "package nl.nlportal.y");
  assert.deepEqual(checkCopyrightHeaders([{ status: "M", path: KT, before: RITENSE, after: changed }]), []);
});

test("a changed year in a Ritense header fails and names the original header", () => {
  const [melding] = checkCopyrightHeaders([
    { status: "M", path: KT, before: RITENSE, after: body("2015-2027 Den Haag, Ritense, the Netherlands.") },
  ]);
  assert.match(melding, /A\.kt/);
  assert.match(melding, /2015-2026 Den Haag, Ritense/);
});

test("replacing a Ritense header by the PinkRoccade header fails", () => {
  assert.equal(checkCopyrightHeaders([{ status: "M", path: KT, before: RITENSE, after: PINK }]).length, 1);
});

test("a PinkRoccade end year may move up when the file changes", () => {
  assert.deepEqual(checkCopyrightHeaders([{ status: "M", path: KT, before: PINK, after: PINK_BUMPED }]), []);
});

test("a PinkRoccade file may not switch to another owner", () => {
  const [melding] = checkCopyrightHeaders([
    { status: "M", path: KT, before: PINK, after: body("2026 Iemand Anders") },
  ]);
  assert.match(melding, /A\.kt/);
});

test("a moved or copied upstream file keeps its Ritense header", () => {
  assert.deepEqual(
    checkCopyrightHeaders([{ status: "R", oldPath: "backend/old/A.kt", path: KT, before: RITENSE, after: RITENSE }]),
    [],
  );
});

test("a copied file counts as a new file: the PinkRoccade header or the source header passes, no header fails", () => {
  const kopie = { status: "C", oldPath: "backend/core/src/main/kotlin/Old.kt", path: KT, before: RITENSE };
  assert.deepEqual(checkCopyrightHeaders([{ ...kopie, after: `${PINK}fun nieuw()\n` }]), []);
  assert.deepEqual(checkCopyrightHeaders([{ ...kopie, after: RITENSE }]), []);
  const [melding] = checkCopyrightHeaders([{ ...kopie, after: NO_HEADER }]);
  assert.match(melding, /A\.kt/);
  assert.match(melding, /nieuw bestand mist de PinkRoccade-kop/);
});

test("a renamed file with a changed header fails and names the original header", () => {
  const [melding] = checkCopyrightHeaders([
    { status: "R", oldPath: "backend/old/A.kt", path: KT, before: RITENSE, after: PINK },
  ]);
  assert.match(melding, /A\.kt/);
  assert.match(melding, /de bestaande kop is gewijzigd/);
  assert.match(melding, /2015-2026 Den Haag, Ritense/);
});

test("a changed file that never had a header is left alone", () => {
  assert.deepEqual(checkCopyrightHeaders([{ status: "M", path: KT, before: NO_HEADER, after: NO_HEADER + "\n" }]), []);
});

test("files outside the header scope are ignored", () => {
  for (const path of ["README.md", "scripts/x.mjs", "backend/x/build/Gen.kt", "frontend/packages/a/src/x.d.ts",
    "frontend/packages/a/node_modules/m/i.js", "frontend/packages/a/src/generated/g.ts"]) {
    assert.equal(inScope(path), false, path);
    assert.deepEqual(checkCopyrightHeaders([{ status: "A", path, after: NO_HEADER }]), [], path);
  }
  for (const path of [KT, "backend/build.gradle.kts", "frontend/packages/a/src/X.tsx", "keycloak/provider/src/A.kt"]) {
    assert.equal(inScope(path), true, path);
  }
});

function git(cwd, ...args) {
  return execFileSync("git", args, { cwd, encoding: "utf8", stdio: ["ignore", "pipe", "pipe"] });
}

function withRepo(run) {
  const root = mkdtempSync(join(tmpdir(), "check-copyright-"));
  try {
    git(root, "init", "-q", "-b", "main");
    git(root, "config", "user.email", "t@example.org");
    git(root, "config", "user.name", "t");
    git(root, "config", "commit.gpgsign", "false");
    const write = (path, content) => {
      mkdirSync(dirname(join(root, path)), { recursive: true });
      writeFileSync(join(root, path), content);
    };
    write("backend/core/src/main/kotlin/Old.kt", RITENSE);
    git(root, "add", "-A");
    git(root, "commit", "-q", "-m", "basis");
    git(root, "switch", "-q", "-c", "werk");
    return run(root, write);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
}

function cli(root) {
  try {
    execFileSync("node", [SCRIPT, "--root", root, "--base", "main"], { encoding: "utf8", stdio: "pipe" });
    return { code: 0, stderr: "" };
  } catch (e) {
    return { code: e.status, stderr: String(e.stderr) };
  }
}

test("cli: untracked new file with Ritense header fails, with PinkRoccade header passes", () => {
  withRepo((root, write) => {
    write("backend/core/src/main/kotlin/New.kt", RITENSE);
    const rood = cli(root);
    assert.equal(rood.code, 1);
    assert.match(rood.stderr, /New\.kt/);
    write("backend/core/src/main/kotlin/New.kt", PINK);
    assert.equal(cli(root).code, 0);
  });
});

test("cli: a committed change of the Ritense year fails", () => {
  withRepo((root, write) => {
    write("backend/core/src/main/kotlin/Old.kt", body("2015-2027 Den Haag, Ritense, the Netherlands."));
    git(root, "commit", "-q", "-am", "jaar");
    const rood = cli(root);
    assert.equal(rood.code, 1);
    assert.match(rood.stderr, /Old\.kt/);
  });
});

test("cli: a rename of an upstream file with its header unchanged passes", () => {
  withRepo((root) => {
    git(root, "mv", "backend/core/src/main/kotlin/Old.kt", "backend/core/src/main/kotlin/Moved.kt");
    git(root, "commit", "-q", "-am", "verplaatst");
    assert.equal(cli(root).code, 0);
  });
});

test("cli: a small new file that git sees as a copy of an upstream file needs only the PinkRoccade header", () => {
  withRepo((root, write) => {
    // Git zoekt kopieën alleen onder bronbestanden die in dezelfde diff gewijzigd zijn.
    write("backend/core/src/main/kotlin/Old.kt", RITENSE.replace("package nl.nlportal.x", "package nl.nlportal.y"));
    write("backend/core/src/main/kotlin/New.kt", `${PINK}fun nieuw()\n`);
    git(root, "add", "-A");
    git(root, "commit", "-q", "-m", "kopie");
    assert.match(git(root, "diff", "-C", "--name-status", "main"), /^C\d*\s+\S*Old\.kt\s+\S*New\.kt$/m);
    const uit = cli(root);
    assert.equal(uit.code, 0, uit.stderr);
  });
});

test("voegKopToe zet de PinkRoccade-kop met het jaartal boven een nieuw bestand zonder kop", () => {
  const met = voegKopToe(NO_HEADER, 2026);
  assert.match(met, /^\/\*\n \* Copyright 2026 PinkRoccade Local Government B\.V\.\n/);
  assert.ok(met.endsWith(`*/\n${NO_HEADER}`), "de oorspronkelijke inhoud volgt direct na de kop");
  assert.deepEqual(checkCopyrightHeaders([{ status: "A", path: KT, after: met }]), []);
});

test("voegKopToe laat een bestand met een bestaande kop of een shebang ongemoeid", () => {
  assert.equal(voegKopToe(RITENSE, 2026), RITENSE);
  assert.equal(voegKopToe("#!/usr/bin/env node\nconsole.log(1);\n", 2026), "#!/usr/bin/env node\nconsole.log(1);\n");
});

test("cli --fix: een nieuw bestand zonder kop dat git als kopie ziet krijgt de PinkRoccade-kop", () => {
  withRepo((root, write) => {
    write("backend/core/src/main/kotlin/Old.kt", RITENSE.replace("package nl.nlportal.x", "package nl.nlportal.y"));
    write("backend/core/src/main/kotlin/New.kt", "package nl.nlportal.x\n\nfun nieuw()\n");
    git(root, "add", "-A");
    git(root, "commit", "-q", "-m", "kopie zonder kop");
    assert.equal(cli(root).code, 1);
    execFileSync("node", [SCRIPT, "--root", root, "--base", "main", "--fix"], { encoding: "utf8", stdio: "pipe" });
    assert.match(readFileSync(join(root, "backend/core/src/main/kotlin/New.kt"), "utf8"), /PinkRoccade/);
  });
});

const GROTE_BODY = Array.from({ length: 20 }, (_, i) => `fun functie${i}() = ${i}`).join("\n") + "\n";

test("verplaatsing: een body die voor minstens 70% gelijk blijft telt als verplaatsing, anders als nieuw", () => {
  assert.equal(bodyGelijkheid(`${RITENSE}${GROTE_BODY}`, `${PINK}${GROTE_BODY}`), 1);
  assert.equal(bodyGelijkheid(`${RITENSE}${GROTE_BODY}`, `${PINK}class Anders\n`) < VERPLAATSING_DREMPEL, true);
  assert.equal(isVerplaatsing(`${RITENSE}${GROTE_BODY}`, `${PINK}${GROTE_BODY}`), true);
  assert.equal(isVerplaatsing(RITENSE, `${PINK}class Anders(val x: Int)\n`), false);
});

test("cli: een klein nieuw bestand naast een verwijderd Ritense-bestand met andere body is nieuw en krijgt de PinkRoccade-kop", () => {
  withRepo((root, write) => {
    git(root, "rm", "-q", "backend/core/src/main/kotlin/Old.kt");
    write("backend/core/src/main/kotlin/Nieuw.kt", `${PINK}class Nieuw(val x: Int)\n`);
    git(root, "add", "-A");
    git(root, "commit", "-q", "-m", "nieuw naast verwijderd");
    // Git ziet dit door de gedeelde kop als hernoeming; de guard hoort dat als nieuw bestand te toetsen.
    assert.match(git(root, "diff", "-M", "--name-status", "main"), /^R\d*\s/m);
    const uit = cli(root);
    assert.equal(uit.code, 0, uit.stderr);
  });
});

test("cli: een echte verplaatsing met gelijke body en gewijzigde kop faalt", () => {
  withRepo((root, write) => {
    write("backend/core/src/main/kotlin/Old.kt", `${RITENSE}${GROTE_BODY}`);
    git(root, "commit", "-q", "-am", "grotere basis");
    git(root, "switch", "-q", "main");
    git(root, "merge", "-q", "--ff-only", "werk");
    git(root, "switch", "-q", "-c", "verplaats");
    git(root, "rm", "-q", "backend/core/src/main/kotlin/Old.kt");
    write("backend/core/src/main/kotlin/Verplaatst.kt", `${PINK}${GROTE_BODY}`);
    git(root, "add", "-A");
    git(root, "commit", "-q", "-m", "verplaatst met andere kop");
    const rood = cli(root);
    assert.equal(rood.code, 1);
    assert.match(rood.stderr, /Verplaatst\.kt: de bestaande kop is gewijzigd/);
  });
});

test("cli: een kopie met een andere kop volgt de kopie-regel: de PinkRoccade-kop volstaat", () => {
  withRepo((root, write) => {
    write("backend/core/src/main/kotlin/Old.kt", `${RITENSE}${GROTE_BODY}`);
    git(root, "commit", "-q", "-am", "grotere basis");
    git(root, "switch", "-q", "main");
    git(root, "merge", "-q", "--ff-only", "werk");
    git(root, "switch", "-q", "-c", "kopieer");
    write("backend/core/src/main/kotlin/Old.kt", `${RITENSE}${GROTE_BODY}extra()\n`);
    write("backend/core/src/main/kotlin/Kopie.kt", `${PINK}${GROTE_BODY}`);
    git(root, "add", "-A");
    git(root, "commit", "-q", "-m", "kopie");
    assert.match(git(root, "diff", "-C", "--name-status", "main"), /^C\d*\s/m);
    const uit = cli(root);
    assert.equal(uit.code, 0, uit.stderr);
  });
});
