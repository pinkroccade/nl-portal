import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, readFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { procesRunner } from "./uitbesteden.mjs";

const node = process.execPath;

test("de runner geeft status en uitvoer terug en schrijft de uitvoer meteen mee naar het uitvoerbestand", async () => {
  const pad = join(mkdtempSync(join(tmpdir(), "runner-")), "gate.log");
  const r = await procesRunner(node, ["-e", "console.log('hallo'); console.error('oeps'); process.exit(3)"], { uitvoerPad: pad });
  assert.equal(r.status, 3);
  assert.equal(r.timedOut, false);
  assert.match(r.stdout, /hallo/);
  assert.match(r.stderr, /oeps/);
  const log = readFileSync(pad, "utf8");
  assert.match(log, /hallo/);
  assert.match(log, /oeps/);
});

test("een proces dat de timeout overschrijdt wordt met zijn kinderen gestopt en als timeout gemeld", async () => {
  const kleinkind = `require('child_process').spawn(process.execPath, ['-e', 'setInterval(() => {}, 1000)'], { stdio: 'inherit' }); setInterval(() => {}, 1000);`;
  const start = Date.now();
  const r = await procesRunner(node, ["-e", kleinkind], { timeoutMs: 1000 });
  assert.equal(r.timedOut, true);
  assert.ok(Date.now() - start < 15000, "de runner wacht niet op het kleinkind");
});

test("een kleinkind dat de uitvoer openhoudt na het einde van het proces houdt de runner niet vast", async () => {
  const achterblijver = `require('child_process').spawn(process.execPath, ['-e', 'setTimeout(() => {}, 5000)'], { stdio: 'inherit' }).unref(); console.log('klaar');`;
  const start = Date.now();
  const r = await procesRunner(node, ["-e", achterblijver], { timeoutMs: 60000 });
  assert.equal(r.status, 0);
  assert.equal(r.timedOut, false);
  assert.match(r.stdout, /klaar/);
  assert.ok(Date.now() - start < 15000, "na het einde van het proces volgt hooguit een korte wachttijd");
});
