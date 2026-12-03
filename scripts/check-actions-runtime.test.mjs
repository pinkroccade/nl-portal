import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { actionRuntime, checkActionsRuntime, githubHaler, isVerouderdeRuntime, parseUses, verzamelUses } from "./check-actions-runtime.mjs";

const SHA = "a".repeat(40);

test("parseUses leest owner, repo, pad en ref van een gepinde action", () => {
  assert.deepEqual(parseUses(`actions/checkout@${SHA}`), { owner: "actions", repo: "checkout", pad: "", ref: SHA });
  assert.deepEqual(parseUses(`gradle/actions/setup-gradle@${SHA}`), {
    owner: "gradle",
    repo: "actions",
    pad: "setup-gradle",
    ref: SHA,
  });
});

test("parseUses slaat lokale actions, reusable workflows en docker-images over", () => {
  assert.equal(parseUses("./.github/actions/setup-mise"), null);
  assert.equal(parseUses("docker://alpine:3"), null);
  assert.equal(parseUses(`pinkroccade/nl-portal/.github/workflows/x.yml@${SHA}`), null);
});

test("verzamelUses vindt uses-regels, ook met aanhalingstekens en commentaar", () => {
  const yaml = `steps:
  - uses: actions/checkout@${SHA} # v7
  - name: x
    uses: "actions/cache@${SHA}"
  - uses: ./.github/actions/setup-mise
  - run: echo "uses: nep/actie@${SHA}"
`;
  assert.deepEqual(verzamelUses(yaml), [`actions/checkout@${SHA}`, `actions/cache@${SHA}`, "./.github/actions/setup-mise"]);
});

test("actionRuntime leest using uit het runs-blok", () => {
  assert.equal(actionRuntime("name: x\nruns:\n  using: node24\n  main: dist/index.js\n"), "node24");
  assert.equal(actionRuntime("runs:\n  using: 'node20' # oud\n"), "node20");
  assert.equal(actionRuntime("runs:\n  using: composite\n"), "composite");
  assert.equal(actionRuntime("name: zonder runs\n"), null);
});

test("isVerouderdeRuntime faalt op node20 en ouder, niet op node22 of hoger of op composite/docker", () => {
  for (const v of ["node12", "node16", "node20"]) assert.equal(isVerouderdeRuntime(v), true, v);
  for (const v of ["node22", "node24", "composite", "docker", null]) assert.equal(isVerouderdeRuntime(v), false, String(v));
});

function withRepo(files, run) {
  const root = mkdtempSync(join(tmpdir(), "check-actions-runtime-"));
  const opruimen = () => rmSync(root, { recursive: true, force: true });
  try {
    for (const [pad, inhoud] of Object.entries(files)) {
      mkdirSync(dirname(join(root, pad)), { recursive: true });
      writeFileSync(join(root, pad), inhoud);
    }
    return Promise.resolve(run(root)).finally(opruimen);
  } catch (fout) {
    opruimen();
    throw fout;
  }
}

const REPO = {
  ".github/workflows/a.yml": `jobs:\n  j:\n    steps:\n      - uses: acme/oud@${SHA}\n      - uses: acme/nieuw@${SHA}\n`,
  ".github/actions/c/action.yml": `runs:\n  using: composite\n  steps:\n    - uses: acme/oud@${SHA}\n    - uses: acme/sub/pad@${SHA}\n`,
};
const ACTIONS = {
  "acme/oud": "runs:\n  using: node20\n",
  "acme/nieuw": "runs:\n  using: node24\n",
  "acme/sub/pad": "runs:\n  using: node16\n",
};
const haal = async ({ owner, repo, pad }) => ACTIONS[[owner, repo, pad].filter(Boolean).join("/")];

test("checkActionsRuntime meldt elke verouderde action één keer, met de bestanden waarin hij staat", async () => {
  const resultaat = await withRepo(REPO, (root) => checkActionsRuntime(root, haal));
  assert.deepEqual(
    resultaat.verouderd.map((v) => [v.action, v.runtime]),
    [
      ["acme/oud", "node20"],
      ["acme/sub/pad", "node16"],
    ],
  );
  assert.deepEqual(resultaat.verouderd[0].bestanden, [".github/actions/c/action.yml", ".github/workflows/a.yml"]);
  assert.equal(resultaat.gecontroleerd, 3);
});

test("checkActionsRuntime laat een ophaalfout doorklinken in plaats van stil te slagen", async () => {
  await assert.rejects(
    withRepo(REPO, (root) =>
      checkActionsRuntime(root, async () => {
        throw new Error("HTTP 403");
      }),
    ),
    /acme\/oud.*HTTP 403/,
  );
});

test("checkActionsRuntime faalt als een action.yml geen using bevat", async () => {
  await assert.rejects(
    withRepo(REPO, (root) => checkActionsRuntime(root, async () => "name: leeg\n")),
    /geen runs\.using/,
  );
});

test("parseUses weigt ..-segmenten en lege segmenten in het pad", () => {
  assert.equal(parseUses(`acme/repo/../x@${SHA}`), null);
  assert.equal(parseUses(`acme/repo/a/../../b@${SHA}`), null);
  assert.equal(parseUses(`acme/repo//x@${SHA}`), null);
  assert.equal(parseUses(`acme/repo/x/@${SHA}`), null);
  assert.equal(parseUses(`acme/../x@${SHA}`), null);
  assert.equal(parseUses(`acme/./x@${SHA}`), null);
});

test("githubHaler codeert owner, repo en pad per segment", async () => {
  const urls = [];
  const echteFetch = globalThis.fetch;
  globalThis.fetch = async (url) => {
    urls.push(String(url));
    return { ok: true, status: 200, text: async () => "runs:\n  using: node24\n" };
  };
  try {
    await githubHaler("t")({ owner: "ac me", repo: "re#po", pad: "a b/c?d", ref: "r/ef" });
  } finally {
    globalThis.fetch = echteFetch;
  }
  assert.match(urls[0], /\/repos\/ac%20me\/re%23po\/contents\/a%20b\/c%3Fd\/action\.yml\?ref=r%2Fef$/);
});

test("checkActionsRuntime faalt luid op een onleesbare of ontbrekende root", async () => {
  await assert.rejects(checkActionsRuntime(join(tmpdir(), "bestaat-niet-763-xyz"), haal), /niet leesbaar|niet gevonden|ENOENT/);
});

test("checkActionsRuntime faalt als er nul actions gecontroleerd zijn", async () => {
  await assert.rejects(
    withRepo({ ".github/workflows/a.yml": "jobs: {}\n" }, (root) => checkActionsRuntime(root, haal)),
    /geen gepinde actions/,
  );
});

test("githubHaler probeert 403, 429 en 5xx opnieuw en slaagt bij herstel", async () => {
  for (const status of [403, 429, 503]) {
    let aantal = 0;
    const slaap = [];
    const echteFetch = globalThis.fetch;
    globalThis.fetch = async () => {
      aantal += 1;
      return aantal < 3
        ? { ok: false, status, text: async () => "" }
        : { ok: true, status: 200, text: async () => "runs:\n  using: node24\n" };
    };
    try {
      const yaml = await githubHaler("t", async (ms) => slaap.push(ms))({ owner: "a", repo: "b", pad: "", ref: "r" });
      assert.match(yaml, /node24/);
    } finally {
      globalThis.fetch = echteFetch;
    }
    assert.equal(aantal, 3, String(status));
    assert.equal(slaap.length, 2);
    assert.ok(slaap[1] > slaap[0]);
  }
});

test("githubHaler geeft na drie pogingen een harde fout", async () => {
  let aantal = 0;
  const echteFetch = globalThis.fetch;
  globalThis.fetch = async () => {
    aantal += 1;
    return { ok: false, status: 503, text: async () => "" };
  };
  try {
    await assert.rejects(githubHaler("t", async () => {})({ owner: "a", repo: "b", pad: "", ref: "r" }), /HTTP 503/);
  } finally {
    globalThis.fetch = echteFetch;
  }
  assert.equal(aantal, 3);
});

test("githubHaler probeert een 404 niet opnieuw maar valt terug op action.yaml", async () => {
  const urls = [];
  const echteFetch = globalThis.fetch;
  globalThis.fetch = async (url) => {
    urls.push(String(url));
    return String(url).includes("action.yaml?")
      ? { ok: true, status: 200, text: async () => "runs:\n  using: node24\n" }
      : { ok: false, status: 404, text: async () => "" };
  };
  try {
    await githubHaler("t", async () => {})({ owner: "a", repo: "b", pad: "", ref: "r" });
  } finally {
    globalThis.fetch = echteFetch;
  }
  assert.equal(urls.length, 2);
});

test("actionRuntime kan omgaan met commentaar na runs: en met flow-stijl", () => {
  assert.equal(actionRuntime("runs: # let op\n  using: node24\n"), "node24");
  assert.equal(actionRuntime("runs:   \n  using: node20\n"), "node20");
  assert.equal(actionRuntime("runs: { using: node20, main: index.js }\n"), "node20");
  assert.equal(actionRuntime("runs: {using: 'composite', steps: []}\n"), "composite");
});

test("checkActionsRuntime noemt de actie als runs.using niet te lezen is", async () => {
  await assert.rejects(
    withRepo(REPO, (root) => checkActionsRuntime(root, async () => "name: x\n")),
    /acme\/oud.*geen runs\.using/,
  );
});
