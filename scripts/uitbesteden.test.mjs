import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, readFileSync, writeFileSync, mkdirSync, existsSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { STANDAARDTIMEOUTS, beschikbaarheid, besteedUit, controleerWerkpakket, procesRunner, voorcontrole } from "./uitbesteden.mjs";

const SLEUTEL = "geheim-sleutel-123";
const ISSUE = { title: "feat(agent): voeg een verbruikslog toe", body: "Schrijf per run een regel. Geheime brieftekst XYZ." };

function stap(tokens) {
  return JSON.stringify({ type: "step_finish", sessionID: "ses_1", part: { type: "step-finish", tokens } });
}

const TOKENS = { input: 1000, output: 200, reasoning: 50, cache: { read: 5000, write: 0 } };

/** De mise-taak van een aanroep `mise run [--vlag] <taak>`. */
const taakVan = (args) => args.filter((a) => !a.startsWith("-"))[1];
/** De gates: mise-runs behalve de autofix-taken. */
const gateAanroepen = (aanroepen) => aanroepen.filter((a) => a.cmd === "mise" && a.args[0] === "run" && !taakVan(a.args).endsWith(":fix"));
const GEVOLGD = ["x.ts", "src/a.ts", "src/b.test.ts", "frontend/packages/app/src/Index.tsx", "backend/core/A.kt"];
const TAKEN = ["scripts:test", "lint", "test", "frontend:test", "copyright:fix", "frontend:fix", "backend:fix"];

/** Nep-runner: geeft per commando een gescript antwoord en onthoudt elke aanroep. */
function nepRunner({ gates = ["groen"], opencode = [stap(TOKENS)], timeout = [] } = {}) {
  const aanroepen = [];
  let gateRonde = 0;
  const runner = (cmd, args, opties = {}) => {
    aanroepen.push({ cmd, args, opties });
    if (timeout.includes(cmd === "mise" ? taakVan(args) : cmd)) return { status: null, stdout: "", stderr: "half werk", timedOut: true };
    if (cmd === "git" && args[0] === "ls-tree") return { status: 0, stdout: GEVOLGD.join("\n"), stderr: "" };
    if (cmd === "mise" && args[0] === "tasks") return { status: 0, stdout: JSON.stringify(TAKEN.map((name) => ({ name }))), stderr: "" };
    if (cmd === "gh") return { status: 0, stdout: JSON.stringify(ISSUE), stderr: "" };
    if (cmd === "git" && args[0] === "worktree" && args[1] === "list")
      return { status: 0, stdout: "worktree C:/code/nl-portal\nHEAD abc\n", stderr: "" };
    if (cmd === "opencode") return { status: 0, stdout: opencode.join("\n"), stderr: "" };
    if (cmd === "git" && args[0] === "diff") return { status: 0, stdout: "diff --git a/x.ts b/x.ts\n+nieuwe regel\n", stderr: "" };
    if (cmd === "git" && args[0] === "status")
      return { status: 0, stdout: args.includes("-z") ? " M x.ts\0?? nieuw-bestand.ts\0" : " M x.ts\n?? nieuw-bestand.ts\n", stderr: "" };
    if (cmd === "mise" && taakVan(args) === "lint") {
      const uitslag = gates[Math.min(gateRonde, gates.length - 1)];
      gateRonde++;
      return uitslag === "groen"
        ? { status: 0, stdout: "lint ok", stderr: "" }
        : { status: 1, stdout: "", stderr: `src/a.ts:3 fout ronde ${gateRonde}` };
    }
    return { status: 0, stdout: "", stderr: "" };
  };
  return { runner, aanroepen };
}

function omgeving() {
  const map = mkdtempSync(join(tmpdir(), "uitbesteden-"));
  const home = join(map, "home");
  mkdirSync(join(home, ".config", "nl-portal"), { recursive: true });
  writeFileSync(join(home, ".config", "nl-portal", "llm.env"), `LLM_API_KEY=${SLEUTEL}\r\nLLM_API_BASE=https://llm.example/v2\r\n`);
  return { map, home, log: join(map, "state", "llm-verbruik.jsonl"), locks: join(map, "locks") };
}

function opties(o, runner, extra = {}) {
  return {
    issue: 909,
    runner,
    home: o.home,
    env: {},
    logPad: o.log,
    lockMap: o.locks,
    nu: () => new Date("2026-12-05T10:00:00.000Z"),
    ...extra,
  };
}

function logregels(o) {
  return readFileSync(o.log, "utf8").trim().split("\n").map((l) => JSON.parse(l));
}

test("rode gates: de herkansing is een verse sessie met het issue, de diff, de gewijzigde bestanden en de foutuitvoer; daarna groen is één herkansing", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner({ gates: ["rood", "groen"] });

  const resultaat = await besteedUit(opties(o, runner));

  assert.equal(resultaat.uitkomst, "klaar-voor-review");
  assert.equal(resultaat.herkansingen, 1);
  const oc = aanroepen.filter((a) => a.cmd === "opencode");
  assert.equal(oc.length, 2);
  const vervolg = oc[1].args;
  assert.ok(!vervolg.includes("--session"), "geen voortzetting: de herkansing begint met een kleine context");
  const opdracht = oc[1].opties.invoer;
  assert.match(opdracht, /src\/a\.ts:3 fout ronde 1/);
  assert.match(opdracht, /voeg een verbruikslog toe/, "het issue zit erin");
  assert.match(opdracht, /\+nieuwe regel/, "de diff zit erin");
  assert.match(opdracht, /\?\? nieuw-bestand\.ts/, "nieuwe bestanden staan erin");
  const [regel] = logregels(o);
  assert.equal(regel.herkansingen, 1);
  assert.deepEqual(regel.tokens, { input: 2000, output: 500, cached: 10000 });
});

test("steeds rood: standaard na één herkansing geëscaleerd, met het pad van het gatelog voor rework", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner({ gates: ["rood"] });

  const resultaat = await besteedUit(opties(o, runner));

  assert.equal(resultaat.reden, "gates-rood");
  assert.equal(resultaat.herkansingen, 1);
  assert.equal(aanroepen.filter((a) => a.cmd === "opencode").length, 2);
  assert.match(resultaat.gateLog, /gate-2-lint\.log$/);
  assert.ok(resultaat.gateLog.startsWith(resultaat.voortgang));
});

test("een ongeldig aantal herkansingen stopt de run vóór er iets gebeurt", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();
  await assert.rejects(besteedUit(opties(o, runner, { herkansingen: 3 })), /herkansingen/);
  assert.ok(!aanroepen.some((a) => a.cmd === "opencode"));
});

test("met twee herkansingen en drie keer rood: geëscaleerd, met worktree, branch en de laatste gate-uitvoer", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner({ gates: ["rood"] });

  const resultaat = await besteedUit(opties(o, runner, { herkansingen: 2 }));

  assert.equal(resultaat.uitkomst, "geescaleerd");
  assert.equal(resultaat.herkansingen, 2);
  assert.equal(aanroepen.filter((a) => a.cmd === "opencode").length, 3);
  assert.match(resultaat.worktree, /nlp-909-opencode$/);
  assert.match(resultaat.gateUitvoer, /fout ronde 3/);
  const [regel] = logregels(o);
  assert.equal(regel.gates, "rood");
  assert.equal(regel.uitkomst, "geescaleerd");
});

test("zonder token-usage van OpenCode wordt geschat (tekens / 4) en de regel gemarkeerd", async () => {
  const o = omgeving();
  const antwoord = JSON.stringify({ type: "text", sessionID: "ses_1", part: { text: "x".repeat(400) } });
  const { runner } = nepRunner({ opencode: [antwoord] });

  await besteedUit(opties(o, runner));

  const [regel] = logregels(o);
  assert.equal(regel.geschat, true);
  assert.ok(regel.tokens.input > 0, "de opdracht telt als input");
  assert.ok(regel.tokens.output >= 100, "de uitvoer telt als output");
});

test("de logregel bevat nooit de sleutel of de brieftekst; OpenCode krijgt de sleutel wel via de omgeving", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();

  await besteedUit(opties(o, runner));

  const log = readFileSync(o.log, "utf8");
  assert.ok(!log.includes(SLEUTEL));
  assert.ok(!log.includes("Geheime brieftekst"));
  const oc = aanroepen.find((a) => a.cmd === "opencode");
  assert.equal(oc.opties.env.LLM_API_KEY, SLEUTEL);
  assert.equal(oc.opties.env.LLM_API_BASE, "https://llm.example/v2");
});

test("zonder llm.env valt de sleutel terug op de .env van de hoofdcheckout", async () => {
  const o = omgeving();
  const hoofd = join(o.map, "nl-portal");
  mkdirSync(hoofd);
  writeFileSync(join(hoofd, ".env"), "LLM_API_KEY=uit-hoofd\nLLM_API_BASE=https://hoofd.example/v2\n");
  const { runner: basis, aanroepen } = nepRunner();
  const runner = (cmd, args, opt) =>
    cmd === "git" && args[1] === "list" ? { status: 0, stdout: `worktree ${hoofd}\n`, stderr: "" } : basis(cmd, args, opt);

  await besteedUit(opties(o, runner, { home: join(o.map, "leeg-home") }));

  assert.equal(aanroepen.find((a) => a.cmd === "opencode").opties.env.LLM_API_KEY, "uit-hoofd");
});

test("zonder sleutel stopt de run vóór er een worktree of OpenCode-aanroep is", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();

  await assert.rejects(besteedUit(opties(o, runner, { home: join(o.map, "leeg-home") })), /LLM_API_KEY/);
  assert.ok(!aanroepen.some((a) => a.cmd === "opencode" || (a.cmd === "git" && a.args[0] === "worktree" && a.args[1] === "add")));
  assert.ok(!existsSync(o.log));
});

test("een derde gelijktijdige run wordt geweigerd; een afgeronde run geeft zijn plek vrij", async () => {
  const o = omgeving();
  mkdirSync(o.locks, { recursive: true });
  writeFileSync(join(o.locks, "101.lock"), "");
  writeFileSync(join(o.locks, "102.lock"), "");
  const { runner, aanroepen } = nepRunner();

  await assert.rejects(besteedUit(opties(o, runner)), /al twee runs/);
  assert.ok(!aanroepen.some((a) => a.cmd === "opencode"));

  const vrij = omgeving();
  await besteedUit(opties(vrij, nepRunner().runner));
  assert.ok(!existsSync(join(vrij.locks, "909.lock")), "lock is na de run weg");
});

test("bestaat de branch of worktree al, dan stopt de run met de git-fout en zonder OpenCode-aanroep", async () => {
  const o = omgeving();
  const { runner: basis, aanroepen } = nepRunner();
  const runner = (cmd, args, opt) =>
    cmd === "git" && args[1] === "add"
      ? (aanroepen.push({ cmd, args }), { status: 128, stdout: "", stderr: "fatal: a branch named 'x' already exists" })
      : basis(cmd, args, opt);

  await assert.rejects(besteedUit(opties(o, runner)), /already exists/);
  assert.ok(!aanroepen.some((a) => a.cmd === "opencode"));
});

test("OpenCode draait met een eigen server (--standalone), anders negeert de achtergronddienst config en sleutel", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();
  await besteedUit(opties(o, runner));
  assert.ok(aanroepen.find((a) => a.cmd === "opencode").args.includes("--standalone"));
});

test("de effort per rol komt uit llm.env (standaard bouwen high, mechanisch low) en kiest de modelvariant; de logregel noemt hem", async () => {
  const o = omgeving();
  const standaard = nepRunner();
  await besteedUit(opties(o, standaard.runner));
  assert.ok(standaard.aanroepen.find((a) => a.cmd === "opencode").args.includes("tsystems/GLM-5.4-high"));
  assert.equal(logregels(o)[0].effort, "high");

  rmSync(o.log);
  const mechanisch = nepRunner();
  await besteedUit(opties(o, mechanisch.runner, { rol: "mechanisch" }));
  assert.ok(mechanisch.aanroepen.find((a) => a.cmd === "opencode").args.includes("tsystems/DeepSeek-V4.1-Flash-low"));

  rmSync(o.log);
  writeFileSync(
    join(o.home, ".config", "nl-portal", "llm.env"),
    `LLM_API_KEY=${SLEUTEL}\nLLM_API_BASE=https://llm.example/v2\nLLM_EFFORT_BOUWEN=low\n`,
  );
  const laag = nepRunner();
  await besteedUit(opties(o, laag.runner));
  assert.ok(laag.aanroepen.find((a) => a.cmd === "opencode").args.includes("tsystems/GLM-5.4-low"));
});

test("een onbekende effort stopt de run vóór er iets gebeurt", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();
  await assert.rejects(besteedUit(opties(o, runner, { effort: "ultra" })), /effort/i);
  assert.ok(!aanroepen.some((a) => a.cmd === "opencode"));
});

test("het model per rol komt uit llm.env: LLM_MODEL_BOUWEN standaard, LLM_MODEL_MECHANISCH met rol mechanisch", async () => {
  const o = omgeving();
  writeFileSync(
    join(o.home, ".config", "nl-portal", "llm.env"),
    `LLM_API_KEY=${SLEUTEL}\nLLM_API_BASE=https://llm.example/v2\nLLM_MODEL_BOUWEN=Qwen3.8-27B-FP8\nLLM_MODEL_MECHANISCH=DeepSeek-V4.1-Flash\n`,
  );

  const bouwen = nepRunner();
  await besteedUit(opties(o, bouwen.runner));
  assert.ok(bouwen.aanroepen.find((a) => a.cmd === "opencode").args.includes("tsystems/Qwen3.8-27B-FP8-high"));

  rmSync(o.log);
  const mechanisch = nepRunner();
  await besteedUit(opties(o, mechanisch.runner, { rol: "mechanisch" }));
  assert.ok(mechanisch.aanroepen.find((a) => a.cmd === "opencode").args.includes("tsystems/DeepSeek-V4.1-Flash-low"));
  assert.equal(logregels(o)[0].model, "DeepSeek-V4.1-Flash");
});

test("een expliciet model gaat voor llm.env; zonder modelvariabelen geldt GLM-5.4 voor bouwen", async () => {
  const o = omgeving();
  const expliciet = nepRunner();
  await besteedUit(opties(o, expliciet.runner, { model: "DeepSeek-V4.1-Flash" }));
  assert.ok(expliciet.aanroepen.find((a) => a.cmd === "opencode").args.includes("tsystems/DeepSeek-V4.1-Flash-high"));

  const standaard = nepRunner();
  await besteedUit(opties(o, standaard.runner));
  assert.ok(standaard.aanroepen.find((a) => a.cmd === "opencode").args.includes("tsystems/GLM-5.4-high"));
});

test("een onbekende rol stopt de run vóór er iets gebeurt", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();
  await assert.rejects(besteedUit(opties(o, runner, { rol: "reviewen" })), /rol/i);
  assert.ok(!aanroepen.some((a) => a.cmd === "opencode"));
});

test("groene gates in één keer: klaar voor review, geen commit of push, één logregel met de tokens van OpenCode", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();

  const resultaat = await besteedUit(opties(o, runner));

  assert.equal(resultaat.uitkomst, "klaar-voor-review");
  assert.equal(resultaat.herkansingen, 0);
  assert.equal(resultaat.branch, "feat/voeg-een-verbruikslog-toe-909");
  assert.ok(
    !aanroepen.some((a) => a.cmd === "git" && ["commit", "push"].includes(a.args[0])),
    "de taak commit of pusht niet",
  );
  const [regel] = logregels(o);
  assert.deepEqual(
    { ...regel, duurSeconden: undefined },
    {
      tijdstip: "2026-12-05T10:00:00.000Z",
      issue: 909,
      bron: "opencode",
      model: "GLM-5.4",
      effort: "high",
      tokens: { input: 1000, output: 250, cached: 5000 },
      geschat: false,
      duurSeconden: undefined,
      gates: "groen",
      herkansingen: 0,
      uitkomst: "klaar-voor-review",
    },
  );
});

test("elke gate en elke OpenCode-sessie krijgt een timeout; de gates schrijven hun uitvoer meteen naar de voortgangsmap", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();

  const resultaat = await besteedUit(opties(o, runner, { timeouts: { sessieMs: 1111, gateMs: 2222 } }));

  assert.equal(aanroepen.find((a) => a.cmd === "opencode").opties.timeoutMs, 1111);
  const gates = gateAanroepen(aanroepen);
  assert.deepEqual(gates.map((a) => taakVan(a.args)), ["lint", "test"]);
  assert.ok(gates[0].args.includes("--continue-on-error"), "lint toont alle fouten in één ronde");
  for (const g of gates) {
    assert.equal(g.opties.timeoutMs, 2222);
    assert.ok(g.opties.uitvoerPad.startsWith(resultaat.voortgang), "gate-uitvoer staat in de voortgangsmap");
  }
});

test("de eerste sessie krijgt timeouts.sessieMs en de herkansing na rode gates timeouts.herkansingMs (standaard 20 minuten); de melding noemt de timeout van die sessie", async () => {
  // [timeouts van de aanroeper, welke sessie loopt vast, verwachte timeout per sessie, minuten in de melding]
  for (const [timeouts, vastlopers, verwacht, minuten] of [
    [undefined, 1, [40 * 60_000], 40],
    [{ sessieMs: 1111, gateMs: 2222 }, 2, [1111, 20 * 60_000], 20],
    [{ sessieMs: 1111, gateMs: 2222, herkansingMs: 5 * 60_000 }, 2, [1111, 5 * 60_000], 5],
  ]) {
    const o = omgeving();
    const { runner: basis } = nepRunner({ gates: ["rood"] });
    const sessieTimeouts = [];
    const runner = (cmd, args, opt) => {
      if (cmd !== "opencode") return basis(cmd, args, opt);
      sessieTimeouts.push(opt.timeoutMs);
      return sessieTimeouts.length === vastlopers ? { status: null, stdout: "", stderr: "", timedOut: true } : basis(cmd, args, opt);
    };

    const resultaat = await besteedUit(opties(o, runner, { timeouts }));

    assert.deepEqual(sessieTimeouts, verwacht, `sessies bij ${JSON.stringify(timeouts) ?? "standaard"}`);
    assert.equal(resultaat.reden, "timeout");
    const log = readFileSync(join(resultaat.voortgang, "voortgang.log"), "utf8");
    assert.ok(log.includes(`einde opencode-sessie ${vastlopers}: timeout na ${minuten} min`), log);
  }
  assert.equal(STANDAARDTIMEOUTS.herkansingMs, 20 * 60_000);
});

test("een gate die de timeout overschrijdt: geëscaleerd met reden timeout, zonder herkansing", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner({ timeout: ["test"] });

  const resultaat = await besteedUit(opties(o, runner));

  assert.equal(resultaat.uitkomst, "geescaleerd");
  assert.equal(resultaat.reden, "timeout");
  assert.equal(resultaat.herkansingen, 0);
  assert.equal(aanroepen.filter((a) => a.cmd === "opencode").length, 1);
  const [regel] = logregels(o);
  assert.equal(regel.uitkomst, "geescaleerd");
  assert.equal(regel.reden, "timeout");
});

test("een OpenCode-sessie die de timeout overschrijdt: geëscaleerd met reden timeout, zonder gates", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner({ timeout: ["opencode"] });

  const resultaat = await besteedUit(opties(o, runner));

  assert.equal(resultaat.reden, "timeout");
  assert.equal(gateAanroepen(aanroepen).length, 0);
});

test("het voortgangslog noemt elke fase met start, einde en uitkomst", async () => {
  const o = omgeving();
  const { runner } = nepRunner({ gates: ["rood", "groen"] });

  const resultaat = await besteedUit(opties(o, runner));

  const log = readFileSync(join(resultaat.voortgang, "voortgang.log"), "utf8");
  for (const fase of [/start opencode-sessie 1/, /einde opencode-sessie 1/, /einde gate lint: rood/, /start opencode-sessie 2/, /einde gate test: groen/, /uitkomst klaar-voor-review/]) {
    assert.match(log, fase);
  }
  assert.ok(!log.includes(SLEUTEL));
});

test("OpenCode krijgt nooit een codegraph-config", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();
  await besteedUit(opties(o, runner));
  assert.ok(!aanroepen.some((a) => a.cmd === "codegraph"));
  assert.match(aanroepen.find((a) => a.cmd === "opencode").opties.env.OPENCODE_CONFIG, /opencode\.json$/);
});

const PAKKET = {
  opdracht: "Exporteer de foutcomponent en toon hem bij een lege configuratie.",
  bestanden: ["x.ts", "src/**/*.test.ts"],
  buitenScope: ["app-dev blijft ongemoeid"],
  acceptatie: ["Een lege GRAPHQL_URI geeft een melding"],
  gerichteTest: ["scripts:test"],
};

test("met een werkpakket: de opdracht noemt de opdracht, de toegestane bestanden, de scope, de acceptatie en de gerichte test, niet de issuetekst", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();
  const statusZonderNieuw = (cmd, args, opt) =>
    cmd === "git" && args[0] === "status" ? { status: 0, stdout: " M x.ts\0", stderr: "" } : runner(cmd, args, opt);

  await besteedUit(opties(o, statusZonderNieuw, { werkpakket: PAKKET }));

  const brief = aanroepen.find((a) => a.cmd === "opencode").opties.invoer;
  for (const deel of [/Exporteer de foutcomponent/, /- x\.ts/, /src\/\*\*\/\*\.test\.ts/, /app-dev blijft ongemoeid/, /lege GRAPHQL_URI/, /mise run scripts:test/, /ESCALATIE:/, /voeg een verbruikslog toe/]) {
    assert.match(brief, deel);
  }
  assert.ok(!brief.includes("Geheime brieftekst"), "het werkpakket vervangt de issuetekst");
});

test("met een werkpakket draait eerst de gerichte test; is die rood, dan volgen lint en test pas in de volgende ronde", async () => {
  const o = omgeving();
  const { runner: basis, aanroepen } = nepRunner();
  let ronde = 0;
  const runner = (cmd, args, opt) => {
    if (cmd === "git" && args[0] === "status") return { status: 0, stdout: " M x.ts\0", stderr: "" };
    if (cmd === "mise" && taakVan(args) === "scripts:test") {
      aanroepen.push({ cmd, args, opties: opt });
      return ronde++ === 0 ? { status: 1, stdout: "", stderr: "1 test faalt" } : { status: 0, stdout: "", stderr: "" };
    }
    return basis(cmd, args, opt);
  };

  const resultaat = await besteedUit(opties(o, runner, { werkpakket: PAKKET }));

  assert.equal(resultaat.uitkomst, "klaar-voor-review");
  assert.deepEqual(
    gateAanroepen(aanroepen).map((a) => taakVan(a.args)),
    ["scripts:test", "scripts:test", "lint", "test"],
  );
  assert.match(aanroepen.filter((a) => a.cmd === "opencode")[1].opties.invoer, /1 test faalt/);
});

test("een gewijzigd bestand buiten het werkpakket: geëscaleerd met reden buiten-scope, zonder gates", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();

  const resultaat = await besteedUit(opties(o, runner, { werkpakket: PAKKET }));

  assert.equal(resultaat.uitkomst, "geescaleerd");
  assert.equal(resultaat.reden, "buiten-scope");
  assert.deepEqual(resultaat.buitenScope, ["nieuw-bestand.ts"]);
  assert.equal(gateAanroepen(aanroepen).length, 0);
  assert.equal(logregels(o)[0].reden, "buiten-scope");
});

test("meldt OpenCode ESCALATIE, dan stopt de run met die melding en zonder gates", async () => {
  const o = omgeving();
  const tekst = JSON.stringify({ type: "text", part: { text: "Ik heb y.ts nodig.\nESCALATIE: y.ts valt buiten het werkpakket" } });
  const { runner, aanroepen } = nepRunner({ opencode: [tekst, stap(TOKENS)] });

  const resultaat = await besteedUit(opties(o, runner, { werkpakket: PAKKET }));

  assert.equal(resultaat.reden, "agent");
  assert.match(resultaat.melding, /y\.ts valt buiten het werkpakket/);
  assert.equal(gateAanroepen(aanroepen).length, 0);
});

test("een onvolledig werkpakket of een verboden gerichte test stopt de run vóór er iets gebeurt", async () => {
  for (const [pakket, fout] of [
    [{ opdracht: "x" }, /bestanden/],
    [{ ...PAKKET, opdracht: "" }, /opdracht/],
    [{ ...PAKKET, gerichteTest: ["agent:uitbesteden"] }, /gerichteTest/],
    [{ ...PAKKET, gerichteTest: ["lint; rm -rf /"] }, /gerichteTest/],
  ]) {
    const o = omgeving();
    const { runner, aanroepen } = nepRunner();
    await assert.rejects(besteedUit(opties(o, runner, { werkpakket: pakket })), fout);
    assert.ok(!aanroepen.some((a) => a.cmd === "opencode" || a.args[0] === "worktree" && a.args[1] === "add"));
  }
});

test("het voorbeeldwerkpakket in mise-tasks/agent is geldig", () => {
  const voorbeeld = JSON.parse(readFileSync(new URL("../mise-tasks/agent/werkpakket.voorbeeld.json", import.meta.url), "utf8"));
  assert.doesNotThrow(() => controleerWerkpakket(voorbeeld));
});

test("de scope-controle leest git status met -z: een hernoeming telt met het nieuwe pad en niet-ASCII-namen kloppen", async () => {
  const o = omgeving();
  const { runner: basis, aanroepen } = nepRunner();
  const runner = (cmd, args, opt) =>
    cmd === "git" && args[0] === "status" && args.includes("-z")
      ? (aanroepen.push({ cmd, args }), { status: 0, stdout: "R  nieuw.ts\0oud.ts\0?? café.ts\0", stderr: "" })
      : basis(cmd, args, opt);

  const resultaat = await besteedUit(opties(o, runner, { werkpakket: { ...PAKKET, bestanden: ["nieuw.ts", "café.ts"] } }));

  assert.equal(resultaat.uitkomst, "klaar-voor-review", JSON.stringify(resultaat.buitenScope));
});

test("een escalatie vóór de gates logt dat de gates niet gedraaid zijn", async () => {
  const o = omgeving();
  const { runner } = nepRunner();
  await besteedUit(opties(o, runner, { werkpakket: PAKKET }));
  assert.equal(logregels(o)[0].gates, "niet-gedraaid");
});

test("met een variant krijgen worktree, branch, lock en logregel een eigen naam, zodat varianten van één issue naast elkaar draaien", async () => {
  const o = omgeving();
  mkdirSync(o.locks, { recursive: true });
  writeFileSync(join(o.locks, "909.lock"), "");
  const { runner, aanroepen } = nepRunner();

  const resultaat = await besteedUit(opties(o, runner, { variant: "glm-low" }));

  assert.match(resultaat.worktree, /nlp-909-opencode-glm-low$/);
  assert.equal(resultaat.branch, "feat/voeg-een-verbruikslog-toe-909-glm-low");
  const add = aanroepen.find((a) => a.cmd === "git" && a.args[1] === "add");
  assert.deepEqual(add.args.slice(2, 4), ["-b", "feat/voeg-een-verbruikslog-toe-909-glm-low"]);
  assert.equal(logregels(o)[0].variant, "glm-low");
});

test("een variant met andere tekens dan letters, cijfers en streepjes stopt de run vóór er iets gebeurt", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();
  await assert.rejects(besteedUit(opties(o, runner, { variant: "../x" })), /variant/i);
  assert.ok(!aanroepen.some((a) => a.cmd === "opencode"));
});

test("een werkpakket met een pad in een onbekende map of een onbekende gerichte test stopt vóór worktree en OpenCode, met alle bevindingen", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();
  const pakket = { ...PAKKET, bestanden: ["x.ts", "src/nieuw.ts", "onbekend/map/a.ts", "nergens/**/*.kt"], gerichteTest: ["scripts:test", "bestaat:niet"] };

  await assert.rejects(besteedUit(opties(o, runner, { werkpakket: pakket })), (e) => {
    for (const deel of ["onbekend/map/a.ts", "nergens/**/*.kt", "bestaat:niet"]) assert.ok(e.message.includes(deel), `${deel} in: ${e.message}`);
    assert.ok(!e.message.includes("src/nieuw.ts"), "een nieuw bestand in een bestaande map mag");
    return true;
  });
  assert.ok(!aanroepen.some((a) => a.cmd === "opencode" || (a.args[0] === "worktree" && a.args[1] === "add")));
  const lsTree = aanroepen.find((a) => a.args[0] === "ls-tree");
  assert.ok(lsTree.args.includes("origin/main"), "toetst tegen de basis van de nieuwe worktree");
});

test("met een basis (de integratiebranch van een epic) komen voorcontrole en worktree van die branch in plaats van main", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();

  await besteedUit(opties(o, runner, { werkpakket: PAKKET, basis: "feat/afval-616" }));

  const git = (sub) => aanroepen.find((a) => a.cmd === "git" && a.args[0] === sub);
  assert.deepEqual(git("fetch").args.slice(0, 3), ["fetch", "origin", "feat/afval-616"]);
  assert.ok(git("ls-tree").args.includes("origin/feat/afval-616"));
  const add = aanroepen.find((a) => a.cmd === "git" && a.args[0] === "worktree" && a.args[1] === "add");
  assert.equal(add.args.at(-1), "origin/feat/afval-616");
  assert.ok(!aanroepen.some((a) => a.cmd === "git" && a.args.includes("origin/main")), "main is dan niet de basis van voorcontrole of worktree");
});

test("met een basis anders dan main haalt de run ook origin/main op (copyright:check toetst tegen een actuele main); bij main blijft het bij één fetch", async () => {
  const fetches = (aanroepen) => aanroepen.filter((a) => a.cmd === "git" && a.args[0] === "fetch").map((a) => a.args.slice(1));

  const o = omgeving();
  const { runner, aanroepen } = nepRunner();
  await besteedUit(opties(o, runner, { werkpakket: PAKKET, basis: "epic/x" }));
  assert.deepEqual(
    fetches(aanroepen),
    [
      ["origin", "epic/x", "--quiet"],
      ["origin", "main", "--quiet"],
    ],
  );

  const hoofd = omgeving();
  const opMain = nepRunner();
  await besteedUit(opties(hoofd, opMain.runner, { werkpakket: PAKKET }));
  assert.deepEqual(fetches(opMain.aanroepen), [["origin", "main", "--quiet"]], "geen tweede fetch van main");
});

test("een basis die geen branchnaam is (of als git-optie of refspec gelezen kan worden) stopt de run vóór er iets gebeurt", async () => {
  for (const basis of ["x; rm -rf", "--upload-pack=x", "main..feat", "main:feat", "-"]) {
    const o = omgeving();
    const { runner, aanroepen } = nepRunner();
    await assert.rejects(besteedUit(opties(o, runner, { basis })), /basis/i, basis);
    assert.deepEqual(aanroepen, [], `geen enkele aanroep bij ${basis}`);
  }
});

test("vóór elke gateronde draait de autofix: frontend of backend alleen als daar iets gewijzigd is, copyright altijd", async () => {
  for (const [pad, verwacht] of [
    ["frontend/packages/app/src/Index.tsx", ["frontend:fix", "copyright:fix"]],
    ["backend/core/A.kt", ["backend:fix", "copyright:fix"]],
  ]) {
    const o = omgeving();
    const { runner: basis, aanroepen } = nepRunner({ gates: ["rood", "groen"] });
    const runner = (cmd, args, opt) =>
      cmd === "git" && args[0] === "status" && args.includes("-z") ? { status: 0, stdout: ` M ${pad}\0`, stderr: "" } : basis(cmd, args, opt);

    const resultaat = await besteedUit(opties(o, runner));

    const mise = aanroepen.filter((a) => a.cmd === "mise" && a.args[0] === "run").map((a) => taakVan(a.args));
    assert.deepEqual(mise, [...verwacht, "lint", ...verwacht, "lint", "test"]);
    const fix = aanroepen.find((a) => a.cmd === "mise" && taakVan(a.args) === verwacht[0]);
    assert.ok(fix.opties.uitvoerPad.startsWith(resultaat.voortgang), "de autofix logt in de voortgangsmap");
  }
});

test("een nieuwe map direct onder een bestaande map mag in het werkpakket en staat in het voortgangslog; twee nieuwe niveaus of een nieuwe topmap niet", async () => {
  const o = omgeving();
  const { runner } = nepRunner();
  const zonderStatus = (cmd, args, opt) => (cmd === "git" && args[0] === "status" ? { status: 0, stdout: "", stderr: "" } : runner(cmd, args, opt));
  const pakket = { ...PAKKET, bestanden: ["src/fixtures/**", "src/nieuw/A.kt", "backend/core/sub*/**"] };

  const resultaat = await besteedUit(opties(o, zonderStatus, { werkpakket: pakket }));

  const log = readFileSync(join(resultaat.voortgang, "voortgang.log"), "utf8");
  for (const map of ["src/fixtures/", "src/nieuw/"]) assert.ok(log.includes(map), `${map} in: ${log}`);

  const o2 = omgeving();
  await assert.rejects(besteedUit(opties(o2, nepRunner().runner, { werkpakket: { ...PAKKET, bestanden: ["src/a/b/c.ts", "nieuwetop/x.ts"] } })), (e) => {
    for (const deel of ["src/a/b/c.ts", "nieuwetop/x.ts"]) assert.ok(e.message.includes(deel), `${deel} in: ${e.message}`);
    return true;
  });
});

test("OpenCode, de autofix en de gates draaien met MISE_LOG_LEVEL=error: geen waarschuwingen van mise in de uitvoer", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner({ gates: ["rood", "groen"] });

  await besteedUit(opties(o, runner, { env: { PAD: "x" } }));

  const metMise = aanroepen.filter((a) => a.cmd === "opencode" || (a.cmd === "mise" && a.args[0] === "run"));
  assert.ok(metMise.length > 3);
  for (const a of metMise) {
    assert.equal(a.opties.env?.MISE_LOG_LEVEL, "error", `${a.cmd} ${a.args.join(" ")}`);
    assert.equal(a.opties.env?.PAD, "x", "de rest van de omgeving blijft");
  }
});

test("de werkregels zeggen dat de agent de uitvoer van mise run direct uit het toolresultaat leest", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();

  await besteedUit(opties(o, runner));

  assert.match(aanroepen.find((a) => a.cmd === "opencode").opties.invoer, /Lees de uitvoer van `mise run` direct uit het toolresultaat/);
});

test("verwijderen: de wrapper haalt de paden vóór de eerste sessie weg met git rm, de brief noemt ze en de scopecontrole telt ze niet als buiten het werkpakket", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();
  const status = (cmd, args, opt) =>
    cmd === "git" && args[0] === "status" ? { status: 0, stdout: "D  src/a.ts\0 M x.ts\0", stderr: "" } : runner(cmd, args, opt);

  const resultaat = await besteedUit(opties(o, status, { werkpakket: { ...PAKKET, verwijderen: ["src/a.ts"] } }));

  assert.equal(resultaat.uitkomst, "klaar-voor-review");
  const rm = aanroepen.findIndex((a) => a.cmd === "git" && a.args[0] === "rm");
  const oc = aanroepen.findIndex((a) => a.cmd === "opencode");
  assert.ok(rm >= 0 && rm < oc, "git rm draait vóór de eerste sessie");
  assert.deepEqual(aanroepen[rm].args, ["rm", "-q", "--", "src/a.ts"]);
  assert.match(aanroepen[rm].opties.cwd, /nlp-909-opencode/);
  assert.match(aanroepen[oc].opties.invoer, /## Al verwijderd door de wrapper\n- src\/a\.ts/);
});

test("verwijderen: een pad dat niet op origin/main staat is een bevinding van de voorcontrole; een lege of verkeerde lijst wordt geweigerd", async () => {
  const o = omgeving();
  const { runner, aanroepen } = nepRunner();

  await assert.rejects(besteedUit(opties(o, runner, { werkpakket: { ...PAKKET, verwijderen: ["src/bestaat-niet.ts", "src/**"] } })), (e) => {
    for (const deel of ["src/bestaat-niet.ts", "src/**"]) assert.ok(e.message.includes(deel), `${deel} in: ${e.message}`);
    return true;
  });
  assert.ok(!aanroepen.some((a) => a.cmd === "git" && a.args[0] === "rm"));
  assert.throws(() => controleerWerkpakket({ ...PAKKET, verwijderen: "src/a.ts" }), /verwijderen/);
  assert.deepEqual(controleerWerkpakket(PAKKET).verwijderen, []);
});

test("beschikbaarheid: ja met sleutel en basis-URL uit een van de bronnen, anders nee met een reden zonder de sleutel", () => {
  assert.deepEqual(beschikbaarheid([{}, { LLM_API_KEY: SLEUTEL, LLM_API_BASE: "https://llm.example/v2" }]), { beschikbaar: true, reden: "LLM_API_KEY en LLM_API_BASE gevonden" });
  for (const bronnen of [[{}], [{ LLM_API_KEY: SLEUTEL }], [{ LLM_API_BASE: "https://llm.example/v2" }]]) {
    const r = beschikbaarheid(bronnen);
    assert.equal(r.beschikbaar, false);
    assert.match(r.reden, /llm\.env/);
    assert.ok(!r.reden.includes(SLEUTEL));
  }
});

test("lange gate-uitvoer en diff: de opdracht gaat via stdin naar OpenCode, geen argument wordt lang (Windows: ENAMETOOLONG boven 32767 tekens)", async () => {
  const o = omgeving();
  const { runner: basis, aanroepen } = nepRunner({ gates: ["rood", "groen"] });
  const lang = "x".repeat(100_000);
  const runner = (cmd, args, opt) => {
    if (cmd === "git" && args[0] === "diff") return { status: 0, stdout: `diff --git a/x.ts b/x.ts\n+"${lang}"\n`, stderr: "" };
    const r = basis(cmd, args, opt);
    return cmd === "mise" && taakVan(args) === "lint" && r.status !== 0 ? { ...r, stderr: `${lang}\n${r.stderr}` } : r;
  };

  const resultaat = await besteedUit(opties(o, runner));

  assert.equal(resultaat.herkansingen, 1);
  const oc = aanroepen.filter((a) => a.cmd === "opencode");
  assert.equal(oc.length, 2);
  for (const { args } of oc) assert.ok(args.join(" ").length < 1000, `opencode-argumenten zijn kort: ${args.join(" ").length} tekens`);
  assert.match(oc[1].opties.invoer, /src\/a\.ts:3 fout ronde 1/, "de foutuitvoer zit in de opdracht op stdin");
});

test("procesRunner geeft invoer via stdin en sluit stdin daarna", async () => {
  const tekst = `regel 1\n${"é".repeat(50_000)}\n`;
  const r = await procesRunner(process.execPath, ["-e", "process.stdin.pipe(process.stdout)"], { invoer: tekst });
  assert.equal(r.status, 0);
  assert.equal(r.stdout, tekst);
});

test("voorcontrole: een gerichte test die commits of de werkboom tegen git toetst, is een bevinding met het alternatief", () => {
  const taken = ["docs:capabilities-check", "docs:capabilities", "helm:docs-touched", "helm:upgrade-notes-check", "scripts:test"];
  const pakket = { bestanden: ["x.ts"], gerichteTest: ["docs:capabilities-check", "helm:docs-touched", "helm:upgrade-notes-check", "scripts:test"] };

  const { bevindingen } = voorcontrole(pakket, { gevolgd: ["x.ts"], taken });

  assert.equal(bevindingen.length, 3);
  assert.match(bevindingen[0], /docs:capabilities-check.*docs:capabilities/);
  assert.ok(!bevindingen.some((b) => b.includes("scripts:test")));
});

const FANOUT = [
  { trigger: "backend/arch/snapshot/a.snapshot", gevolgen: ["frontend/taxonomie.ts", "frontend/melding.ts"], reden: "een nieuwe of gewijzigde foutcode moet in de frontend-foutentaxonomie" },
];

test("fan-out: zonder trigger in bestanden geen bevinding; met trigger maar zonder gevolg een bevinding die trigger, ontbrekend pad en reden noemt; met trigger en gevolgen geen", () => {
  const gevolgd = [...FANOUT[0].gevolgen, FANOUT[0].trigger, "x.ts"];
  const controle = (bestanden) => voorcontrole({ bestanden, gerichteTest: [] }, { gevolgd, taken: [], fanout: FANOUT }).bevindingen;

  assert.deepEqual(controle(["x.ts"]), []);
  assert.deepEqual(controle(["frontend/taxonomie.ts"]), [], "een gevolg zonder trigger is gewoon werk");

  const bevindingen = controle(["x.ts", FANOUT[0].trigger]);
  // Per ontbrekend gevolg één bevinding.
  assert.equal(bevindingen.length, 2);
  for (const [i, gevolg] of FANOUT[0].gevolgen.entries()) {
    assert.match(bevindingen[i], /backend\/arch\/snapshot\/a\.snapshot/, "de trigger");
    assert.ok(bevindingen[i].includes(gevolg), `${gevolg} in: ${bevindingen[i]}`);
    assert.match(bevindingen[i], /frontend-foutentaxonomie/, "de reden");
  }

  assert.deepEqual(controle(["x.ts", FANOUT[0].trigger, ...FANOUT[0].gevolgen]), []);
  assert.deepEqual(controle(["x.ts", FANOUT[0].trigger, "frontend/taxonomie.ts", "frontend/melding.ts"]), []);
  // Een glob dekt een trigger of gevolg net als een letterlijk pad.
  assert.deepEqual(controle(["x.ts", "backend/arch/**/*.snapshot", "frontend/**"]), []);
  const [bevinding] = controle(["x.ts", "backend/arch/**/*.snapshot", "frontend/taxonomie.ts"]);
  assert.ok(bevinding.includes("frontend/melding.ts"), "de glob dekt de trigger, maar niet beide gevolgen");
});

test("mise-tasks/agent/fanout.json is geldig en laadt standaard: een array met per koppeling een trigger, een niet-lege gevolgen-lijst en een reden", () => {
  const fanout = JSON.parse(readFileSync(new URL("../mise-tasks/agent/fanout.json", import.meta.url), "utf8"));

  assert.ok(Array.isArray(fanout));
  assert.deepEqual(
    fanout.map((k) => k.trigger),
    [
      "backend/architecture-test/src/test/resources/foutcodes.snapshot",
      "docker-compose/imports/tenants/00000099000000000001.yaml",
    ],
  );
  for (const { trigger, gevolgen, reden } of fanout) {
    assert.ok(typeof trigger === "string" && trigger, "trigger ontbreekt");
    assert.ok(Array.isArray(gevolgen) && gevolgen.length > 0, `gevolgen van ${trigger} zijn leeg`);
    assert.ok(typeof reden === "string" && reden.trim(), `reden van ${trigger} ontbreekt`);

    // Zonder eigen regels laadt de voorcontrole dit bestand.
    const { bevindingen } = voorcontrole({ bestanden: [trigger], gerichteTest: [] }, { gevolgd: [trigger, ...gevolgen], taken: [] });
    assert.equal(bevindingen.length, gevolgen.length);
    for (const bevinding of bevindingen) {
      for (const deel of [trigger, ...gevolgen, reden]) assert.ok(bevinding.includes(deel), `${deel} in: ${bevinding}`);
    }
    assert.deepEqual(voorcontrole({ bestanden: [trigger, ...gevolgen], gerichteTest: [] }, { gevolgd: [trigger, ...gevolgen], taken: [] }).bevindingen, []);
  }
});
