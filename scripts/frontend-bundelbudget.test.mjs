import { test } from "node:test";
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { randomBytes } from "node:crypto";
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { beoordeel, meetPackage } from "./frontend-bundelbudget.mjs";

const SCRIPT = fileURLToPath(new URL("./frontend-bundelbudget.mjs", import.meta.url));
const KB = 1024;

function withRepo(files, run) {
  const root = mkdtempSync(join(tmpdir(), "bundelbudget-"));
  try {
    for (const [path, inhoud] of Object.entries(files)) {
      mkdirSync(dirname(join(root, path)), { recursive: true });
      writeFileSync(join(root, path), inhoud);
    }
    return run(root);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
}

const budget = (maxKb) => JSON.stringify({ packages: { ui: { dir: "dist", maxGzipKb: maxKb } } });
const grootJs = randomBytes(4 * KB).toString("hex");

test("meetPackage telt gzip van js en css, niet van d.ts, fonts of andere bestanden", () => {
  withRepo(
    { "dist/index.js": "a".repeat(5000), "dist/sub/x.css": "b".repeat(5000), "dist/index.d.ts": "c".repeat(9000), "dist/f.woff2": "d" },
    (root) => {
      const meting = meetPackage(join(root, "dist"));
      assert.deepEqual(meting.bestanden.sort(), ["index.js", "sub/x.css"]);
      assert.ok(meting.gzipBytes > 0 && meting.gzipBytes < 200);
    },
  );
});

test("beoordeel meldt een overschrijding leesbaar, met package, maat, budget en uitweg", () => {
  const { ok, regels } = beoordeel({ ui: { gzipBytes: 12 * KB } }, { ui: { maxGzipKb: 10 } });
  assert.equal(ok, false);
  const tekst = regels.join("\n");
  assert.match(tekst, /ui/);
  assert.match(tekst, /12\.0 kB/);
  assert.match(tekst, /10\.0 kB/);
  assert.match(tekst, /bundelbudget\.json/);
});

test("beoordeel slaagt binnen het budget", () => {
  assert.equal(beoordeel({ ui: { gzipBytes: 9 * KB } }, { ui: { maxGzipKb: 10 } }).ok, true);
});

test("beoordeel faalt op een package zonder budget en op een budget zonder meting", () => {
  assert.equal(beoordeel({ nieuw: { gzipBytes: 1 } }, {}).ok, false);
  assert.equal(beoordeel({}, { weg: { maxGzipKb: 1 } }).ok, false);
});

test("CLI: exit 1 en melding bij overschrijding, exit 0 binnen budget", () => {
  withRepo({ "frontend/dist/index.js": grootJs, "frontend/bundelbudget.json": budget(0.1) }, (root) => {
    assert.throws(
      () => execFileSync("node", [SCRIPT, "--root", root], { stdio: "pipe" }),
      (fout) => fout.status === 1 && /overschreden/.test(String(fout.stderr)),
    );
  });
  withRepo({ "frontend/dist/index.js": grootJs, "frontend/bundelbudget.json": budget(50) }, (root) => {
    execFileSync("node", [SCRIPT, "--root", root], { stdio: "pipe" });
  });
});

test("CLI: ontbrekende build geeft een duidelijke fout", () => {
  withRepo({ "frontend/bundelbudget.json": budget(50) }, (root) => {
    assert.throws(
      () => execFileSync("node", [SCRIPT, "--root", root], { stdio: "pipe" }),
      (fout) => fout.status === 1 && /frontend:build/.test(String(fout.stderr)),
    );
  });
});

test("beoordeel faalt op een gemeten package zonder bestanden: een lege build is geen 0 kB", () => {
  const { ok, regels } = beoordeel({ ui: { gzipBytes: 0, bestanden: [] } }, { ui: { maxGzipKb: 10 } });
  assert.equal(ok, false);
  assert.match(regels.join("\n"), /geen .*bestanden/);
});

test("CLI: een bestaande maar lege dist is een fout", () => {
  withRepo({ "frontend/dist/.gitkeep": "", "frontend/bundelbudget.json": budget(50) }, (root) => {
    assert.throws(
      () => execFileSync("node", [SCRIPT, "--root", root], { stdio: "pipe" }),
      (fout) => fout.status === 1 && /geen .*bestanden/.test(String(fout.stderr)),
    );
  });
});

test("CLI: een workspace-package zonder budgetregel laat de check falen", () => {
  withRepo(
    {
      "frontend/dist/index.js": grootJs,
      "frontend/bundelbudget.json": budget(50),
      "frontend/packages/nieuw/package.json": JSON.stringify({ name: "@nl-portal/nieuw" }),
    },
    (root) => {
      assert.throws(
        () => execFileSync("node", [SCRIPT, "--root", root], { stdio: "pipe" }),
        (fout) => fout.status === 1 && /nieuw.*geen budget/.test(String(fout.stderr)),
      );
    },
  );
});

test("CLI: een workspace-package met een budgetregel of een gemotiveerde uitzondering slaagt", () => {
  const budgetten = JSON.stringify({
    packages: {
      ui: { dir: "dist", maxGzipKb: 50 },
      e2e: { uitgezonderd: "testpackage zonder bundel" },
    },
  });
  withRepo(
    {
      "frontend/dist/index.js": grootJs,
      "frontend/bundelbudget.json": budgetten,
      "frontend/packages/ui/package.json": JSON.stringify({ name: "ui" }),
      "frontend/packages/e2e/package.json": JSON.stringify({ name: "e2e" }),
    },
    (root) => {
      execFileSync("node", [SCRIPT, "--root", root], { stdio: "pipe" });
    },
  );
});

test("de overschrijdingsmelding waarschuwt dat een library haar geexternaliseerde dependencies niet meetelt", () => {
  const { regels } = beoordeel({ ui: { gzipBytes: 12 * KB, bestanden: ["index.js"] } }, { ui: { maxGzipKb: 10 } });
  assert.match(regels.join("\n"), /externe dependencies|geexternaliseerd|geëxternaliseerd/);
});
