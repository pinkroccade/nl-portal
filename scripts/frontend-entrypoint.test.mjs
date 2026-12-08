import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { existsSync, mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { shellPad } from "./lib/shell.mjs";

const appMap = join(dirname(fileURLToPath(import.meta.url)), "..", "frontend/packages/app");
const entrypoint = join(appMap, "entrypoint.sh");
const template = join(appMap, "public/config.template.js");
// Geen waarden die op een POSIX-pad lijken: de sh van Git for Windows (MSYS) herschrijft die naar een Windows-pad.
const GRAPHQL_URI = "https://portal.example/graphql";
const REST_URI = "https://portal.example/api";

/** Of `programma` gestart kan worden (het staat op het pad). */
const startbaar = (programma, args) => {
  const r = spawnSync(programma, args, { stdio: "ignore" });
  return !r.error;
};

const sh = shellPad("sh");
const overslaan = !startbaar(sh, ["-c", "exit 0"])
  ? "`sh` staat niet op het pad"
  : !startbaar("envsubst", ["--version"])
    ? "`envsubst` staat niet op het pad"
    : false;

/** Draait entrypoint.sh met de gegeven omgevingsvariabelen (niet-genoemde variabelen zijn uitgezet). */
function draaiEntrypoint(env) {
  const map = mkdtempSync(join(tmpdir(), "frontend-entrypoint-"));
  try {
    const uit = join(map, "config.js");
    const omgeving = { ...process.env, ...env, CONFIG_TEMPLATE: template, CONFIG_OUT: uit };
    for (const naam of ["GRAPHQL_URI", "REST_URI"]) if (!(naam in env)) delete omgeving[naam];
    const r = spawnSync(sh, [entrypoint], { env: omgeving, encoding: "utf8" });
    return { status: r.status, stderr: r.stderr, config: existsSync(uit) ? readFileSync(uit, "utf8") : null };
  } finally {
    rmSync(map, { recursive: true, force: true });
  }
}

test("entrypoint.sh houdt de standaardpaden van het image aan", () => {
  const script = readFileSync(entrypoint, "utf8");
  assert.match(script, /\$\{CONFIG_TEMPLATE:-\/usr\/share\/nginx\/html\/config\.template\.js\}/);
  assert.match(script, /\$\{CONFIG_OUT:-\/tmp\/config\.js\}/);
});

test("met GRAPHQL_URI en REST_URI gezet schrijft entrypoint.sh een gevulde config.js en stopt met exitcode 0", { skip: overslaan }, () => {
  const r = draaiEntrypoint({ GRAPHQL_URI, REST_URI });
  assert.equal(r.status, 0, r.stderr);
  assert.match(r.config, new RegExp(`^window\\.GRAPHQL_URI = "${GRAPHQL_URI}";$`, "m"));
  assert.match(r.config, new RegExp(`^window\\.REST_URI = "${REST_URI}";$`, "m"));
  assert.doesNotMatch(r.config, /\$\{/);
});

test("een lege of ontbrekende GRAPHQL_URI of REST_URI laat entrypoint.sh stoppen met exitcode 1 en de variabele op stderr noemen", { skip: overslaan }, () => {
  const gevallen = [
    ["GRAPHQL_URI", { GRAPHQL_URI: "", REST_URI }],
    ["GRAPHQL_URI", { REST_URI }],
    ["REST_URI", { GRAPHQL_URI, REST_URI: "" }],
    ["REST_URI", { GRAPHQL_URI }],
  ];
  for (const [naam, env] of gevallen) {
    const r = draaiEntrypoint(env);
    assert.equal(r.status, 1, `${naam}: ${JSON.stringify(env)}`);
    assert.match(r.stderr, new RegExp(`\\b${naam}\\b`), `${naam}: ${JSON.stringify(env)}`);
  }
});
