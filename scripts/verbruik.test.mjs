import { test } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { mkdtempSync, readFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { leesLog, samenvatten } from "./verbruik.mjs";

const SCRIPT = fileURLToPath(new URL("./verbruik.mjs", import.meta.url));

function cli(log, ...args) {
  return spawnSync("node", [SCRIPT, ...args], {
    encoding: "utf8",
    env: { ...process.env, NL_PORTAL_VERBRUIKSLOG: log },
  });
}

test("cli: een Claude-regel toevoegen en daarna rapporteren; Claude heeft geen prijs, dus 'prijs onbekend'", () => {
  const log = join(mkdtempSync(join(tmpdir(), "verbruik-")), "sub", "llm-verbruik.jsonl");
  const toevoegen = cli(log, "claude", "909", "claude-opus-5-5", "12000", "3000");
  assert.equal(toevoegen.status, 0, toevoegen.stderr);

  const r = JSON.parse(readFileSync(log, "utf8").trim());
  assert.equal(r.bron, "claude");
  assert.equal(r.issue, 909);
  assert.equal(r.model, "claude-opus-5-5");
  assert.deepEqual(r.tokens, { input: 12000, output: 3000, cached: 0 });
  assert.equal(r.geschat, true);

  const rapport = cli(log);
  assert.equal(rapport.status, 0, rapport.stderr);
  assert.match(rapport.stdout, /claude-opus-5-5/);
  assert.match(rapport.stdout, /prijs onbekend/);
});

test("cli: een ontbrekend log geeft een nette melding en exit 0", () => {
  const log = join(mkdtempSync(join(tmpdir(), "verbruik-")), "bestaat-niet.jsonl");
  const r = cli(log);
  assert.equal(r.status, 0);
  assert.match(r.stdout, /nog geen verbruik/i);
});

test("cli: een Claude-regel zonder geldige getallen faalt zonder te schrijven", () => {
  const log = join(mkdtempSync(join(tmpdir(), "verbruik-")), "llm-verbruik.jsonl");
  const r = cli(log, "claude", "909", "claude-opus-5-5", "veel", "3000");
  assert.notEqual(r.status, 0);
  assert.match(r.stderr, /Gebruik/);
});

const PRIJZEN = {
  valuta: "EUR",
  modellen: {
    "GLM-5.4": { input: 1.4, output: 4.4, cached: 0.21 },
    "DeepSeek-V4.1-Flash": { input: 0.3, output: 1.2, cached: 0.045 },
  },
};

function regel(over = {}) {
  return {
    tijdstip: "2026-12-05T10:00:00.000Z",
    issue: 909,
    bron: "opencode",
    model: "GLM-5.4",
    tokens: { input: 1_000_000, output: 100_000, cached: 2_000_000 },
    geschat: false,
    duurSeconden: 60,
    gates: "groen",
    herkansingen: 0,
    uitkomst: "klaar-voor-review",
    ...over,
  };
}

test("rekent de euro's per model uit de prijstabel: 1M input, 0,1M output en 2M cached bij GLM-5.4 is 2,26", () => {
  const rapport = samenvatten([regel()], PRIJZEN);
  assert.equal(rapport.perModel["GLM-5.4"].euro, 2.26);
  assert.deepEqual(rapport.perModel["GLM-5.4"].tokens, { input: 1_000_000, output: 100_000, cached: 2_000_000 });
});

test("een model zonder prijs krijgt geen euro's (onbekend, niet nul), ook niet in de som per issue", () => {
  const rapport = samenvatten([regel(), regel({ bron: "claude", model: "claude-opus-5-5" })], PRIJZEN);
  assert.equal(rapport.perModel["claude-opus-5-5"].euro, null);
  assert.equal(rapport.perIssue["909"].euro, null);
});

test("leesLog slaat kapotte en onvolledige regels over en meldt hun regelnummer; lege regels tellen niet", () => {
  const tekst = [JSON.stringify(regel()), "{kapot", "", JSON.stringify({ issue: 1 }), JSON.stringify(regel())].join("\n");
  const { regels, fouten } = leesLog(tekst);
  assert.equal(regels.length, 2);
  assert.deepEqual(
    fouten.map((f) => f.regel),
    [2, 4],
  );
});

test("leesLog van een leeg of ontbrekend log geeft niets terug", () => {
  assert.deepEqual(leesLog(""), { regels: [], fouten: [] });
  assert.deepEqual(leesLog(undefined), { regels: [], fouten: [] });
});

test("vat samen per dag en per bron, en --sinds laat oudere regels weg", () => {
  const regels = [
    regel({ tijdstip: "2026-11-30T23:59:00.000Z" }),
    regel({ tijdstip: "2026-12-01T08:00:00.000Z" }),
    regel({ tijdstip: "2026-12-01T09:00:00.000Z", bron: "claude", model: "claude-sonnet-5-5" }),
  ];
  const rapport = samenvatten(regels, PRIJZEN, { sinds: "2026-12-01" });
  assert.deepEqual(Object.keys(rapport.perDag), ["2026-12-01"]);
  assert.equal(rapport.perDag["2026-12-01"].runs, 2);
  assert.equal(rapport.perBron.opencode.runs, 1);
  assert.equal(rapport.perBron.claude.runs, 1);
});
