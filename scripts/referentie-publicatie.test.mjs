import { test } from "node:test";
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { mkdtempSync, readFileSync, writeFileSync, existsSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { BRON, bytesGelijk, structuurProblemen } from "./referentie-publicatie.mjs";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const HEAD = execFileSync("git", ["rev-parse", "HEAD"], { cwd: ROOT }).toString().trim();
const script = join(ROOT, "scripts", "referentie-publicatie.mjs");
const gecommit = () => JSON.parse(readFileSync(join(ROOT, BRON), "utf8"));
const metVeld = (extra) => {
  const r = gecommit();
  r.velden[0] = { ...r.velden[0], ...extra };
  return r;
};

test("het gecommitte referentie.json bevat alleen de velden van ADR 0038", () => {
  assert.deepEqual(structuurProblemen(gecommit()), []);
});

test("een onbekend veld (bijvoorbeeld een waarde) wordt geweigerd", () => {
  assert.match(structuurProblemen(metVeld({ waarde: "https://geheim.example" })).join("\n"), /velden\[0\].*waarde/);
});

test("de sleutel standaard is toegestaan, met een tekst, getal, boolean, lijst of map", () => {
  for (const standaard of ["PT15M", 5, true, [], ["a"], {}, { a: 1 }]) {
    assert.deepEqual(structuurProblemen(metVeld({ standaard, verplicht: false, nietErfbaar: false })), [], JSON.stringify(standaard));
  }
});

test("een standaard die null is (niet ingesteld) is toegestaan", () => {
  assert.deepEqual(structuurProblemen(metVeld({ standaard: null, verplicht: false, nietErfbaar: false })), []);
});

test("een standaard bij een verplicht of niet-erfbaar veld wordt geweigerd", () => {
  assert.match(structuurProblemen(metVeld({ standaard: "x", verplicht: true, nietErfbaar: false })).join("\n"), /velden\[0\].standaard/);
  assert.match(structuurProblemen(metVeld({ standaard: "x", verplicht: false, nietErfbaar: true })).join("\n"), /velden\[0\].standaard/);
});

test("een onbekende sleutel op het topniveau wordt geweigerd", () => {
  assert.match(structuurProblemen({ ...gecommit(), tenant: "x" }).join("\n"), /tenant/);
});

test("een onbekende sleutel in een enumwaarde wordt geweigerd", () => {
  const r = gecommit();
  r.enums[0].waarden[0] = { ...r.enums[0].waarden[0], geheim: "x" };
  assert.match(structuurProblemen(r).join("\n"), /enums\[0\].*geheim/);
});

test("een ontbrekende versie wordt geweigerd", () => {
  const { versie: _weg, ...rest } = gecommit();
  assert.match(structuurProblemen(rest).join("\n"), /versie/);
});

test("bytesGelijk is streng: één byte verschil telt", () => {
  assert.equal(bytesGelijk(Buffer.from("a\n"), Buffer.from("a\n")), true);
  assert.equal(bytesGelijk(Buffer.from("a\n"), Buffer.from("a\r\n")), false);
});

test("klaarzetten schrijft een byte-gelijke kopie van het bestand op de commit", () => {
  const uit = mkdtempSync(join(tmpdir(), "ref-"));
  execFileSync("node", [script, "klaarzetten", "--ref", HEAD, "--uit", uit], { cwd: ROOT });
  const bestand = join(uit, "referentie.json");
  assert.ok(existsSync(bestand));
  const blob = execFileSync("git", ["show", `${HEAD}:${BRON}`], { cwd: ROOT, maxBuffer: 1 << 26 });
  assert.ok(bytesGelijk(readFileSync(bestand), blob));
});

test("--bestaand dat afwijkt faalt: een gepubliceerde versie wordt nooit overschreven", () => {
  const uit = mkdtempSync(join(tmpdir(), "ref-"));
  const bestaand = join(uit, "oud.json");
  writeFileSync(bestaand, '{"versie":1,"velden":[],"enums":[]}\n');
  assert.throws(
    () => execFileSync("node", [script, "klaarzetten", "--ref", HEAD, "--uit", join(uit, "uit"), "--bestaand", bestaand], { cwd: ROOT, stdio: "pipe" }),
    (e) => e.status === 1 && /wijkt af/.test(String(e.stderr)),
  );
});

test("--bestaand dat gelijk is slaagt en meldt dat er niets te uploaden valt", () => {
  const uit = mkdtempSync(join(tmpdir(), "ref-"));
  const bestaand = join(uit, "bestaand.json");
  writeFileSync(bestaand, execFileSync("git", ["show", `${HEAD}:${BRON}`], { cwd: ROOT, maxBuffer: 1 << 26 }));
  const out = execFileSync("node", [script, "klaarzetten", "--ref", HEAD, "--uit", join(uit, "uit"), "--bestaand", bestaand], { cwd: ROOT }).toString();
  assert.match(out, /gelijk/);
});

test("een ref die het bestand niet kent faalt", () => {
  const uit = mkdtempSync(join(tmpdir(), "ref-"));
  assert.throws(() => execFileSync("node", [script, "klaarzetten", "--ref", "0000000000000000000000000000000000000000", "--uit", uit], { cwd: ROOT, stdio: "pipe" }));
});

test("een ref die geen volledige sha is wordt geweigerd (branch, korte sha, optie)", () => {
  const uit = mkdtempSync(join(tmpdir(), "ref-"));
  for (const ref of ["HEAD", "main", HEAD.slice(0, 12), "--help", `${HEAD}\n`]) {
    assert.throws(
      () => execFileSync("node", [script, "klaarzetten", "--ref", ref, "--uit", uit], { cwd: ROOT, stdio: "pipe" }),
      (e) => e.status === 1 && /40 hexadecimale/.test(String(e.stderr)),
      ref,
    );
  }
});

test("een commit zonder het bestand faalt met een duidelijke melding", () => {
  const leeg = execFileSync("git", ["hash-object", "-t", "commit", "-w", "--stdin"], {
    cwd: ROOT,
    input: `tree 4b825dc642cb6eb9a060e54bf8d69288fbee4904\nauthor t <t@t> 0 +0000\ncommitter t <t@t> 0 +0000\n\nleeg\n`,
  }).toString().trim();
  const uit = mkdtempSync(join(tmpdir(), "ref-"));
  assert.throws(
    () => execFileSync("node", [script, "klaarzetten", "--ref", leeg, "--uit", uit], { cwd: ROOT, stdio: "pipe" }),
    (e) => e.status === 1 && /bestaat niet/.test(String(e.stderr)),
  );
});

test("een genest waardeveld in een type wordt geweigerd", () => {
  const r = metVeld({ type: { soort: "lijst", element: { soort: "string", waarde: "x", geheim: "y" } } });
  assert.match(structuurProblemen(r).join("\n"), /type\.element.*geheim/);
});
