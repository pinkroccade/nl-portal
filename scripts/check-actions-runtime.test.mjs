import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { actionRuntime, checkActionsRuntime, isVerouderdeRuntime, parseUses, verzamelUses } from "./check-actions-runtime.mjs";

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
