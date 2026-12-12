#!/usr/bin/env node
// Besteed een GitHub-issue uit aan OpenCode met een T-Systems-model (#909). Gebruik:
//   mise run agent:uitbesteden -- <issue> [opties]   (alle opties: GEBRUIK onderaan dit bestand)
// Toetst een werkpakket eerst tegen origin/<basis> (voorcontrole; standaard main, binnen een epic de integratiebranch),
// zet daarvandaan een worktree en branch klaar, draait OpenCode
// headless met het werkpakket (of anders het issue) als opdracht, daarna per ronde de autofix (Prettier, ESLint --fix,
// Spotless, copyright-kop) en de gates (gerichte test uit het werkpakket, mise run lint, mise run test), met standaard
// één herkansing. Elke sessie en gate heeft een timeout; het voortgangslog per run toont fase, duur en uitvoer.
// Werkwijze en routering: site/development/workflows/uitbesteden.md.
// Commit en PR doet de regisseur na review. Elke run schrijft één regel in het verbruikslog (zie verbruik.mjs);
// prompts en sleutels komen er nooit in.
import { spawn, spawnSync } from "node:child_process";
import { appendFileSync, createWriteStream, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { logPad as standaardLogPad, schrijfRegel } from "./verbruik.mjs";

/** Standaard T-Systems-model per rol; LLM_MODEL_BOUWEN en LLM_MODEL_MECHANISCH in llm.env overschrijven ze. */
export const STANDAARDMODELLEN = { bouwen: "GLM-5.4", mechanisch: "DeepSeek-V4.1-Flash" };
/**
 * Reasoning-effort per rol; LLM_EFFORT_BOUWEN en LLM_EFFORT_MECHANISCH overschrijven ze. Bouwen op high: in de
 * benchmark (#909) was GLM-5.4 high op elk ticket minstens zo goed als medium en toch sneller en goedkoper.
 */
export const STANDAARDEFFORT = { bouwen: "high", mechanisch: "low" };
/** De efforts waarvoor mise-tasks/agent/opencode.json per model een variant `<model>-<effort>` heeft. */
export const EFFORTS = ["minimal", "low", "medium", "high"];
// Lint met --continue-on-error: alle lintfouten in één ronde, niet alleen de eerste falende subtaak. In de
// benchmark (#909) kostte elke extra ronde voor een volgende lintfout 5 tot 10 minuten.
const GATES = [
  ["run", "--continue-on-error", "lint"],
  ["run", "test"],
];
/** De mise-taak van `mise run [--vlag] <taak>`. */
const taakVan = (args) => args.filter((a) => !a.startsWith("-"))[1];

export function hoofdcheckout(r) {
  return r.stdout.split(/\r?\n/)[0].replace(/^worktree /, "").trim();
}

function branchNaam(titel, issue) {
  const m = /^(feat|fix|docs|refactor|test|build|ci|chore)(\([^)]*\))?!?:\s*(.*)$/.exec(titel);
  const type = m ? m[1] : "feat";
  const slug = (m ? m[3] : titel)
    .toLowerCase()
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/[^a-z0-9]+/g, "-")
    .split("-")
    .filter(Boolean)
    .slice(0, 5)
    .join("-");
  return `${type}/${slug}-${issue}`;
}

/** Telt de tokens uit de JSON-uitvoer van `opencode run --format json` (één event per regel). */
export function telTokens(stdout) {
  const totaal = { input: 0, output: 0, cached: 0 };
  let gevonden = false;
  for (const lijn of stdout.split(/\r?\n/)) {
    let event;
    try {
      event = JSON.parse(lijn);
    } catch {
      continue;
    }
    const t = event?.part?.tokens;
    if (event?.type !== "step_finish" || !t) continue;
    gevonden = true;
    totaal.input += t.input ?? 0;
    totaal.output += (t.output ?? 0) + (t.reasoning ?? 0);
    totaal.cached += t.cache?.read ?? 0;
  }
  return { tokens: totaal, gevonden };
}

/**
 * Herkansingen in OpenCode na rode gates. Standaard één: een herkansing is een verse sessie plus alle gates (5–10
 * minuten); een kleine restfout herstelt de regisseur sneller met een Haiku- of Sonnet-subagent (rework).
 */
export const STANDAARD_HERKANSINGEN = 1;
const MAX_HERKANSINGEN = 2;
const MAX_GELIJKTIJDIG = 2;
const OPENCODE_CONFIG = fileURLToPath(new URL("../mise-tasks/agent/opencode.json", import.meta.url));
/** Fan-out-regels voor de voorcontrole: raakt een werkpakket het triggerpad, dan horen de gevolgpaden er ook in. */
const FANOUT_PAD = fileURLToPath(new URL("../mise-tasks/agent/fanout.json", import.meta.url));
/**
 * Bovengrenzen per fase. Een losse run van lint en test duurt samen ±3 minuten; pilot #900 hing zonder grens
 * anderhalf uur in een gate. Een sessie van pilot #893 duurde ruim een uur bij effort max; bij medium ±35 minuten.
 * Een herkansing herstelt alleen de oorzaak van een rode gate en krijgt de helft van een eerste sessie (#1050).
 */
export const STANDAARDTIMEOUTS = { sessieMs: 40 * 60_000, herkansingMs: 20 * 60_000, gateMs: 15 * 60_000 };

/** De fan-out-regels uit een JSON-bestand: een array met per koppeling een trigger, gevolgen en een reden. */
function laadFanout(pad = FANOUT_PAD) {
  return JSON.parse(readFileSync(pad, "utf8"));
}

function leesEnvBestand(pad) {
  if (!existsSync(pad)) return {};
  const waarden = {};
  for (const lijn of readFileSync(pad, "utf8").split(/\r?\n/)) {
    const m = /^\s*([A-Z0-9_]+)\s*=\s*(.*?)\s*$/.exec(lijn);
    if (m) waarden[m[1]] = m[2].replace(/^(['"])(.*)\1$/, "$2");
  }
  return waarden;
}

/**
 * Haalt LLM_API_KEY en LLM_API_BASE op: uit de omgeving, anders ~/.config/nl-portal/llm.env,
 * anders de .env van de hoofdcheckout.
 */
export function envBronnen({ env, home, hoofd }) {
  return [env, leesEnvBestand(join(home, ".config", "nl-portal", "llm.env")), leesEnvBestand(join(hoofd, ".env"))];
}

/** Model per rol: een expliciet model, anders LLM_MODEL_<ROL> (omgeving, llm.env, .env), anders de standaard. */
function kiesModel({ rol, model, bronnen }) {
  if (!(rol in STANDAARDMODELLEN)) {
    throw new Error(`Onbekende rol "${rol}"; kies uit: ${Object.keys(STANDAARDMODELLEN).join(", ")}.`);
  }
  if (model) return model;
  const variabele = `LLM_MODEL_${rol.toUpperCase()}`;
  return bronnen.map((b) => b[variabele]).find(Boolean) ?? STANDAARDMODELLEN[rol];
}

/**
 * Reasoning-effort per rol: expliciet, anders LLM_EFFORT_<ROL>, anders de standaard. T-Systems zet GLM-5.4
 * zonder effort op `max`; dat maakte pilot #893 traag en duur. De config kent per model een variant per effort.
 */
function kiesEffort({ rol, effort, bronnen }) {
  const gekozen = effort || bronnen.map((b) => b[`LLM_EFFORT_${rol.toUpperCase()}`]).find(Boolean) || STANDAARDEFFORT[rol];
  if (!EFFORTS.includes(gekozen)) {
    throw new Error(`Onbekende effort "${gekozen}"; kies uit: ${EFFORTS.join(", ")}.`);
  }
  return gekozen;
}

/**
 * Kan deze machine uitbesteden? Ja als een bron LLM_API_KEY en LLM_API_BASE heeft; OpenCode zelf installeert mise via
 * de tools van de taak. `/implement` vraagt dit via `mise run agent:beschikbaar`; zonder externe model bouwt Claude zelf.
 */
export function beschikbaarheid(bronnen) {
  return bronnen.some((b) => b.LLM_API_KEY && b.LLM_API_BASE)
    ? { beschikbaar: true, reden: "LLM_API_KEY en LLM_API_BASE gevonden" }
    : { beschikbaar: false, reden: "LLM_API_KEY en LLM_API_BASE ontbreken in de omgeving, ~/.config/nl-portal/llm.env en de .env van de hoofdcheckout" };
}

function laadSleutel(bronnen) {
  const bron = bronnen.find((b) => b.LLM_API_KEY && b.LLM_API_BASE);
  if (!bron) {
    throw new Error(
      "LLM_API_KEY en LLM_API_BASE ontbreken: zet ze in ~/.config/nl-portal/llm.env (of in de .env van de hoofdcheckout).",
    );
  }
  return { LLM_API_KEY: bron.LLM_API_KEY, LLM_API_BASE: bron.LLM_API_BASE };
}

// Locks van deze run; bij Ctrl+C ruimt stopAlles ze op (process.exit slaat de finally van besteedUit over).
const locks = new Set();

function neemLock(map, issue) {
  mkdirSync(map, { recursive: true });
  const bezet = readdirSync(map).filter((f) => f.endsWith(".lock"));
  if (bezet.length >= MAX_GELIJKTIJDIG) {
    throw new Error(
      `Er lopen al twee runs (${bezet.join(", ")} in ${map}). Wacht tot er een klaar is, of verwijder een achtergebleven lock.`,
    );
  }
  const pad = join(map, `${issue}.lock`);
  writeFileSync(pad, `${process.pid}\n`, { flag: "wx" });
  locks.add(pad);
  return pad;
}

/** Schatting als OpenCode geen usage geeft: tekens / 4, alleen als indicatie van de omvang. */
function schatTokens(opdracht, stdout) {
  let tekst = "";
  for (const lijn of stdout.split(/\r?\n/)) {
    try {
      tekst += JSON.parse(lijn)?.part?.text ?? "";
    } catch {
      tekst += lijn;
    }
  }
  return { input: Math.ceil(opdracht.length / 4), output: Math.ceil(tekst.length / 4), cached: 0 };
}
const MAX_FOUTUITVOER = 6000;

/**
 * Draait de gates tot de eerste rode; geeft de staart van de uitvoer van die gate terug. De uitvoer gaat ook direct
 * naar een bestand in de voortgangsmap, zodat een hangende of afgebroken gate te onderzoeken blijft.
 */
async function draaiGates({ runner, cwd, env, gates, gateMs, voortgang, ronde, meld }) {
  for (const args of gates) {
    const naam = taakVan(args);
    meld(`start gate ${naam} (ronde ${ronde})`);
    const uitvoerPad = join(voortgang, `gate-${ronde}-${naam.replace(/[^a-z0-9]+/gi, "-")}.log`);
    const r = await runner("mise", args, { cwd, env, timeoutMs: gateMs, uitvoerPad });
    const uitvoer = `${r.stdout}\n${r.stderr}`.slice(-MAX_FOUTUITVOER);
    if (r.timedOut) {
      meld(`einde gate ${naam}: timeout na ${Math.round(gateMs / 60_000)} min`);
      return { groen: false, timeout: true, gate: `mise ${args.join(" ")}`, uitvoer, log: uitvoerPad };
    }
    meld(`einde gate ${naam}: ${r.status === 0 ? "groen" : "rood"}`);
    if (r.status !== 0) return { groen: false, gate: `mise ${args.join(" ")}`, uitvoer, log: uitvoerPad };
  }
  return { groen: true, uitvoer: "" };
}

const MAX_DIFF = 20000;

// Gedeelde werkregels. Uit pilot #893: de agent draaide zelf herhaald de volledige gates, las gegenereerde en
// grote bestanden, en liep vast op geweigerde commando's. Zeg vooraf wat de wrapper doet en wat niet mag.
const WERKREGELS = [
  "Werkregels:",
  "- Werk alleen in deze map. Commit, push en verwijder niets; laat geen hulpbestanden of logbestanden achter.",
  "- Werk test-first. Draai alleen gerichte controles (bijvoorbeeld één testbestand met `mise run frontend:test`",
  "  of `mise run backend:test`); de volledige `mise run lint` en `mise run test` draait de wrapper na afloop: niet zelf draaien.",
  "- Lees geen gegenereerde of grote bestanden (*.svg, lockfiles, node_modules, build-uitvoer, *.log).",
  "- Lees de uitvoer van `mise run` direct uit het toolresultaat.",
  "- Toegestaan in de shell: `mise run …`, `git diff`, `git status`, `git log`, `git show`, `git branch --show-current`. Andere commando's worden",
  "  geweigerd: probeer geen varianten.",
  "- Stop zodra de wijziging af is en de gerichte test groen is. Vat in drie regels samen wat je deed.",
];

function issueTekst(data) {
  return [`# ${data.title}`, "", data.body ?? ""].join("\n");
}

// Een gerichte test is een mise-taak; taken die de run, PR's, sessies of worktrees beheren horen er niet bij.
const TAAKNAAM = /^[a-z0-9][a-z0-9:_-]*$/;
const VERBODEN_TAKEN = /^(agent|pr|sessie|worktree):/;

/**
 * Taken die commits of de werkboom tegen git toetsen. OpenCode commit nooit: zo'n taak is in de worktree altijd rood
 * (#928: docs:capabilities-check) of toetst niets. Per taak het alternatief voor in de opdracht.
 */
const ONGESCHIKT_ALS_GERICHTE_TEST = {
  "docs:capabilities-check": "faalt op elke ongecommitte wijziging in site/; laat de agent `mise run docs:capabilities` draaien en zet de gegenereerde bestanden in bestanden",
  "helm:docs-touched": "vergelijkt commits met een basis; noem CHANGELOG of docs in de opdracht en in bestanden",
  "helm:upgrade-notes-check": "vergelijkt commits met een basis; noem de chart-changelog in de opdracht en in bestanden",
};

/**
 * Controleert een werkpakket: de afgebakende opdracht die de regisseur (Claude) voor OpenCode opstelt, in plaats
 * van de hele issuetekst. Pilot #900 zocht zonder bestandslijst 210 keer rond en wijzigde ook bestanden buiten
 * het issue. Velden: opdracht (tekst), bestanden (paden of globs met * en **), buitenScope, acceptatie, gerichteTest
 * (mise-taken die eerst draaien) en verwijderen (bestaande bestanden die de wrapper vóór de eerste sessie weghaalt).
 */
export function controleerWerkpakket(pakket) {
  const lijst = (naam) => {
    const waarde = pakket[naam] ?? [];
    if (!Array.isArray(waarde) || waarde.some((v) => typeof v !== "string" || !v.trim())) {
      throw new Error(`Werkpakket: ${naam} moet een lijst met tekst zijn.`);
    }
    return waarde;
  };
  if (typeof pakket?.opdracht !== "string" || !pakket.opdracht.trim()) throw new Error("Werkpakket: opdracht ontbreekt.");
  if (lijst("bestanden").length === 0) throw new Error("Werkpakket: bestanden ontbreekt; noem wat aangepast of aangemaakt mag worden.");
  const gerichteTest = lijst("gerichteTest");
  for (const taak of gerichteTest) {
    if (!TAAKNAAM.test(taak) || VERBODEN_TAKEN.test(taak)) throw new Error(`Werkpakket: gerichteTest "${taak}" is geen toegestane mise-taak.`);
  }
  return {
    opdracht: pakket.opdracht.trim(),
    bestanden: lijst("bestanden"),
    buitenScope: lijst("buitenScope"),
    acceptatie: lijst("acceptatie"),
    gerichteTest,
    verwijderen: lijst("verwijderen"),
  };
}

const opsomming = (regels) => regels.map((r) => `- ${r}`);

function werkpakketTekst(data, pakket) {
  return [
    `# ${data.title}`,
    "",
    "## Opdracht",
    pakket.opdracht,
    "",
    "## Bestanden die je mag aanpassen of aanmaken",
    ...opsomming(pakket.bestanden),
    "",
    "Pas geen ander bestand aan en maak er geen aan. Is dat toch nodig, stop dan zonder het te doen en eindig met",
    "één regel `ESCALATIE: <reden>`. Ook als de opdracht onduidelijk is of niet kan: `ESCALATIE: <reden>`.",
    ...(pakket.verwijderen.length
      ? ["", "## Al verwijderd door de wrapper", ...opsomming(pakket.verwijderen), "", "Werk verwijzingen ernaar bij in de toegestane bestanden."]
      : []),
    ...(pakket.buitenScope.length ? ["", "## Buiten scope", ...opsomming(pakket.buitenScope)] : []),
    ...(pakket.acceptatie.length ? ["", "## Acceptatie", ...opsomming(pakket.acceptatie)] : []),
    ...(pakket.gerichteTest.length
      ? ["", "## Gerichte controle", ...opsomming(pakket.gerichteTest.map((t) => `\`mise run ${t}\``))]
      : []),
  ].join("\n");
}

function briefTekst(data, pakket) {
  return pakket ? werkpakketTekst(data, pakket) : issueTekst(data);
}

function opdracht(issue, data, pakket) {
  const kop = pakket ? `Voer het werkpakket voor GitHub-issue #${issue} uit in deze worktree.` : `Voer GitHub-issue #${issue} uit in deze worktree.`;
  return [kop, "", ...WERKREGELS, "", briefTekst(data, pakket)].join("\n");
}

/** Glob met `*` (binnen één map) en `**` (over mappen heen) naar een reguliere expressie. */
function globNaarRegex(glob) {
  const bron = glob
    .replace(/[.+^${}()|[\]\\]/g, "\\$&")
    .replace(/\*\*\//g, "\u0000")
    .replace(/\*\*/g, "\u0001")
    .replace(/\*/g, "[^/]*")
    .replace(/\?/g, "[^/]")
    .replace(/\u0000/g, "(?:.*/)?")
    .replace(/\u0001/g, ".*");
  return new RegExp(`^${bron}$`);
}

/**
 * Paden uit `git status --porcelain -z`: ongequote namen, gescheiden door NUL. Bij een hernoeming of kopie (R, C)
 * volgt het oude pad als los item; dat slaan we over, want het nieuwe pad telt.
 */
function gewijzigdePaden(porcelain) {
  const items = porcelain.split("\0").filter(Boolean);
  const paden = [];
  for (let i = 0; i < items.length; i++) {
    paden.push(items[i].slice(3));
    if (/^[RC]/.test(items[i])) i++;
  }
  return paden;
}

function buitenWerkpakket(porcelain, pakket) {
  const patronen = pakket.bestanden.map(globNaarRegex);
  const verwijderd = new Set(pakket.verwijderen);
  return gewijzigdePaden(porcelain).filter((pad) => !verwijderd.has(pad) && !patronen.some((p) => p.test(pad)));
}

/** Het deel van een pad of glob vóór het eerste jokerteken, tot en met de laatste `/`: de map die moet bestaan. */
function vasteMap(patroon) {
  const tot = patroon.search(/[*?]/);
  const vast = tot >= 0 ? patroon.slice(0, tot) : patroon;
  return vast.slice(0, vast.lastIndexOf("/") + 1);
}

/**
 * De map die een patroon nieuw aanmaakt: één niveau direct onder een bestaande map die geen topmap is, of undefined.
 * Een fixture- of submap is gewoon werk; twee nieuwe niveaus of een nieuwe topmap wijzen eerder op een tikfout.
 */
function nieuweMap(patroon, mappen) {
  const vast = vasteMap(patroon);
  const ouder = vast.slice(0, vast.slice(0, -1).lastIndexOf("/") + 1);
  return ouder && mappen.has(ouder) ? vast : undefined;
}

/**
 * Voorcontrole van een werkpakket tegen de basis van de nieuwe worktree, vóór er een worktree of OpenCode-sessie is.
 * Een pad bestaat, of het is een nieuw bestand in een bestaande map; een glob begint in een bestaande map; een
 * nieuwe map mag één niveau onder een bestaande map (zie [nieuweMap]) en komt in het voortgangslog; een
 * gerichte test is een bestaande mise-taak die zonder commit werkt. In de benchmark (#909) stond een verkeerde bestandsnaam in een werkpakket;
 * zoiets kost anders een hele sessie. Een vergeten gegenereerd bestand of een verkeerde laag vangt dit niet.
 * De fan-out-regels (standaard mise-tasks/agent/fanout.json) vangen een tweede soort vergeten bestand: raakt een pad
 * in bestanden een trigger, dan moet elk gevolg van die koppeling er ook in staan.
 */
export function voorcontrole(pakket, { gevolgd, taken, fanout = laadFanout() }) {
  const mappen = new Set([""]);
  for (const pad of gevolgd) {
    for (let i = pad.indexOf("/"); i >= 0; i = pad.indexOf("/", i + 1)) mappen.add(pad.slice(0, i + 1));
  }
  const bestaand = new Set(gevolgd);
  const bevindingen = [];
  const nieuweMappen = new Set();
  for (const patroon of pakket.bestanden) {
    if (bestaand.has(patroon) || mappen.has(vasteMap(patroon))) continue;
    const nieuw = nieuweMap(patroon, mappen);
    if (nieuw) {
      nieuweMappen.add(nieuw);
      continue;
    }
    bevindingen.push(`bestanden: "${patroon}" ligt in een map die niet bestaat (${vasteMap(patroon) || "/"})`);
  }
  // Een letterlijk pad dekt alleen zichzelf; een glob elk pad waar hij op past.
  const patronen = pakket.bestanden.map(globNaarRegex);
  const dekt = (pad) => patronen.some((p) => p.test(pad));
  for (const { trigger, gevolgen, reden } of fanout) {
    if (!dekt(trigger)) continue;
    for (const pad of gevolgen) {
      if (!dekt(pad)) bevindingen.push(`fan-out: "${trigger}" hoort bij "${pad}", maar dat pad staat niet in bestanden: ${reden}`);
    }
  }
  for (const pad of pakket.verwijderen ?? []) {
    if (!bestaand.has(pad)) bevindingen.push(`verwijderen: "${pad}" staat niet op de basis (noem bestaande bestanden, geen globs)`);
  }
  for (const taak of pakket.gerichteTest) {
    if (!taken.includes(taak)) bevindingen.push(`gerichteTest: "${taak}" is geen mise-taak`);
    else if (ONGESCHIKT_ALS_GERICHTE_TEST[taak]) bevindingen.push(`gerichteTest: "${taak}" werkt niet zonder commit: ${ONGESCHIKT_ALS_GERICHTE_TEST[taak]}`);
  }
  return { bevindingen, nieuweMappen: [...nieuweMappen] };
}

/**
 * Herstelt mechanische fouten vóór de gates: Prettier en ESLint --fix als er in frontend/ iets gewijzigd is,
 * Spotless als er in backend/ iets gewijzigd is, en altijd de copyright-kop van nieuwe bestanden. Geen LLM-werk:
 * in de benchmark kwamen alle herkansingen van #900 door zulke fouten. De uitslag telt niet; de gates oordelen.
 */
async function autofix({ runner, cwd, env, gateMs, voortgang, ronde, meld }) {
  const paden = gewijzigdePaden((await runner("git", ["status", "--porcelain", "-z", "--untracked-files=all"], { cwd })).stdout);
  const taken = [
    ...(paden.some((p) => p.startsWith("frontend/")) ? ["frontend:fix"] : []),
    ...(paden.some((p) => p.startsWith("backend/")) ? ["backend:fix"] : []),
    "copyright:fix",
  ];
  for (const taak of taken) {
    const uitvoerPad = join(voortgang, `gate-${ronde}-autofix-${taak.replace(/[^a-z0-9]+/gi, "-")}.log`);
    const r = await runner("mise", ["run", taak], { cwd, env, timeoutMs: gateMs, uitvoerPad });
    meld(`autofix ${taak}: ${r.timedOut ? "timeout" : r.status === 0 ? "klaar" : `status ${r.status}`}`);
  }
}

/** De laatste regel `ESCALATIE: …` uit de tekst die OpenCode schreef, of undefined. */
function escalatie(stdout) {
  let tekst = "";
  for (const lijn of stdout.split(/\r?\n/)) {
    try {
      tekst += `${JSON.parse(lijn)?.part?.text ?? ""}\n`;
    } catch {
      // geen JSON-event
    }
  }
  return [...tekst.matchAll(/^\s*ESCALATIE:\s*(.+)$/gm)].at(-1)?.[1].trim();
}

/** Herkansing in een verse sessie: alleen het issue, de huidige wijziging en de foutuitvoer, niet de hele geschiedenis. */
function herkansing({ issue, issueData, pakket, gate, status, diff }) {
  const ingekort = diff.length > MAX_DIFF ? `${diff.slice(0, MAX_DIFF)}\n… (ingekort)` : diff;
  return [
    `Herstel issue #${issue}: er is al een wijziging gemaakt in deze worktree, maar de gate \`${gate.gate}\` faalt.`,
    "Herstel alleen de oorzaak van de fout; begin niet opnieuw.",
    "",
    ...WERKREGELS,
    "",
    "## Foutuitvoer",
    "```",
    gate.uitvoer.trim(),
    "```",
    "",
    "## Gewijzigde bestanden (git status --short; ?? = nieuw, lees die zelf)",
    "```",
    status.trim(),
    "```",
    "",
    "## Huidige wijziging (git diff)",
    "```diff",
    ingekort.trim(),
    "```",
    "",
    pakket ? "## Werkpakket" : "## Issue",
    briefTekst(issueData, pakket),
  ].join("\n");
}

export async function besteedUit({
  issue,
  rol = "bouwen",
  model: explicietModel,
  effort: explicieteEffort,
  timeouts = STANDAARDTIMEOUTS,
  runner,
  home = homedir(),
  env = process.env,
  logPad = standaardLogPad(),
  lockMap,
  nu = () => new Date(),
  toon = () => {},
  werkpakket,
  variant,
  basis = "main",
  herkansingen: maxHerkansingen = STANDAARD_HERKANSINGEN,
}) {
  const start = nu();
  const pakket = werkpakket ? controleerWerkpakket(werkpakket) : undefined;
  if (!Number.isInteger(maxHerkansingen) || maxHerkansingen < 0 || maxHerkansingen > MAX_HERKANSINGEN) {
    throw new Error(`Ongeldig aantal herkansingen "${maxHerkansingen}": kies 0 tot en met ${MAX_HERKANSINGEN}.`);
  }
  // Een variant (bijvoorbeeld glm-low) laat runs van één issue naast elkaar bestaan: voor een benchmark per model.
  if (variant !== undefined && !/^[a-z0-9][a-z0-9-]*$/i.test(variant)) {
    throw new Error(`Ongeldige variant "${variant}": alleen letters, cijfers en streepjes.`);
  }
  // De basis is main, of binnen een epic de integratiebranch: dan ziet de agent de tickets die daar al gemerged zijn.
  if (!/^[a-z0-9][a-z0-9._/-]*$/i.test(basis) || basis.includes("..")) {
    throw new Error(`Ongeldige basis "${basis}": geef een branchnaam op origin, zoals main of feat/afval-616.`);
  }
  const label = variant ? `${issue}-${variant}` : String(issue);
  const hoofd = hoofdcheckout(await moet(runner, "git", ["worktree", "list", "--porcelain"]));
  const bronnen = envBronnen({ env, home, hoofd });
  const model = kiesModel({ rol, model: explicietModel, bronnen });
  const effort = kiesEffort({ rol, effort: explicieteEffort, bronnen });
  const llmEnv = laadSleutel(bronnen);
  const lock = neemLock(lockMap ?? join(dirname(logPad), "locks"), label);
  try {
    // Eén map per run met het voortgangslog en de ruwe uitvoer van elke fase; ook na een timeout of Ctrl+C te lezen.
    const voortgang = join(dirname(logPad), "runs", `${label}-${start.toISOString().replace(/[:.]/g, "-")}`);
    mkdirSync(voortgang, { recursive: true });
    const meld = (tekst) => {
      const regel = `${nu().toISOString()} ${tekst}`;
      appendFileSync(join(voortgang, "voortgang.log"), `${regel}\n`);
      toon(regel);
    };
    meld(`run voor issue #${issue}: model ${model}, effort ${effort}; voortgang in ${voortgang}`);
    return await besteed({ issue, variant, basis, pakket, maxHerkansingen, model, effort, timeouts, runner, hoofd, llmEnv, env, logPad, nu, start, voortgang, meld });
  } finally {
    rmSync(lock, { force: true });
    locks.delete(lock);
  }
}

/** Draait een voorbereidend commando; faalt het, dan stopt de run met de uitvoer ervan. */
async function moet(runner, cmd, args, opties) {
  const r = await runner(cmd, args, opties);
  if (r.status !== 0) throw new Error(`${cmd} ${args.join(" ")} faalde:\n${r.stderr || r.stdout}`);
  return r;
}

async function besteed({ issue, variant, basis, pakket, maxHerkansingen, model, effort, timeouts, runner, hoofd, llmEnv, env, logPad, nu, start, voortgang, meld }) {
  const issueData = JSON.parse((await moet(runner, "gh", ["issue", "view", String(issue), "--json", "title,body"])).stdout);
  const achtervoegsel = variant ? `-${variant}` : "";
  const branch = `${branchNaam(issueData.title, issue)}${achtervoegsel}`;
  const worktree = join(dirname(hoofd), "nl-portal-worktrees", `nlp-${issue}-opencode${achtervoegsel}`);
  const basisRef = `origin/${basis}`;
  await moet(runner, "git", ["fetch", "origin", basis, "--quiet"]);
  // De gates (copyright:check) toetsen nieuwe bestanden tegen origin/main; binnen een epic moet die ref actueel zijn.
  if (basis !== "main") await moet(runner, "git", ["fetch", "origin", "main", "--quiet"]);
  if (pakket) {
    const gevolgd = (await moet(runner, "git", ["ls-tree", "-r", "--name-only", basisRef])).stdout.split(/\r?\n/).filter(Boolean);
    const taken = JSON.parse((await moet(runner, "mise", ["tasks", "ls", "--json"])).stdout).map((t) => t.name);
    const { bevindingen, nieuweMappen } = voorcontrole(pakket, { gevolgd, taken });
    if (bevindingen.length) throw new Error(`Werkpakket klopt niet met ${basisRef}:\n- ${bevindingen.join("\n- ")}`);
    for (const map of nieuweMappen) meld(`nieuwe map uit het werkpakket: ${map}`);
  }
  await moet(runner, "git", ["worktree", "add", "-b", branch, worktree, basisRef]);
  meld(`worktree ${worktree} op branch ${branch}, vanaf ${basisRef}`);
  // OpenCode kan niets verwijderen (geen tool, en `git rm` mag niet): de wrapper doet het vooraf, dan werkt de agent vanuit de eindstand.
  if (pakket?.verwijderen.length) {
    await moet(runner, "git", ["rm", "-q", "--", ...pakket.verwijderen], { cwd: worktree });
    meld(`verwijderd uit het werkpakket: ${pakket.verwijderen.join(", ")}`);
  }

  const tokens = { input: 0, output: 0, cached: 0 };
  let geschat = false;
  let sessies = 0;
  // Zonder de waarschuwingen van mise (bijvoorbeeld over een globale tool zonder lock) blijven de toolresultaten van de
  // agent en de gatelogs klein.
  const stilleEnv = { ...env, MISE_LOG_LEVEL: "error" };
  const ocEnv = { ...stilleEnv, ...llmEnv, OPENCODE_CONFIG };
  // Elke vraag is een verse sessie met een eigen server: de context begint klein, en de achtergronddienst
  // van OpenCode (die config en sleutel van zijn eigen start vasthoudt) speelt niet mee. De opdracht gaat via stdin,
  // dat `opencode run` als bericht leest: als argument liep een herkansing met diff en foutuitvoer onder Windows
  // tegen de grens van 32767 tekens voor een commandoregel (#951, spawn ENAMETOOLONG).
  // Een aanroeper die timeouts zonder herkansingMs meegeeft krijgt de standaard van 20 minuten.
  const herkansingMs = timeouts.herkansingMs ?? STANDAARDTIMEOUTS.herkansingMs;
  const vraag = async (tekst, sessieMs) => {
    sessies++;
    meld(`start opencode-sessie ${sessies}`);
    const args = ["run", "--standalone", "--format", "json", "--auto", "--archived", "-m", `tsystems/${model}-${effort}`];
    const uitvoerPad = join(voortgang, `opencode-${sessies}.jsonl`);
    const oc = await runner("opencode", args, { cwd: worktree, env: ocEnv, timeoutMs: sessieMs, uitvoerPad, invoer: tekst });
    const geteld = telTokens(oc.stdout);
    const t = geteld.gevonden ? geteld.tokens : schatTokens(tekst, oc.stdout);
    if (!geteld.gevonden) geschat = true;
    for (const k of Object.keys(tokens)) tokens[k] += t[k];
    const afloop = oc.timedOut ? `timeout na ${Math.round(sessieMs / 60_000)} min` : `status ${oc.status}`;
    meld(`einde opencode-sessie ${sessies}: ${afloop}`);
    return oc;
  };
  // Met een werkpakket draait eerst de gerichte test: is die rood, dan volgen de volledige gates pas na herstel.
  const gateLijst = [...(pakket?.gerichteTest ?? []).map((taak) => ["run", taak]), ...GATES];
  const gates = async (ronde) => {
    await autofix({ runner, cwd: worktree, env: stilleEnv, gateMs: timeouts.gateMs, voortgang, ronde, meld });
    return draaiGates({ runner, cwd: worktree, env: stilleEnv, gates: gateLijst, gateMs: timeouts.gateMs, voortgang, ronde, meld });
  };

  // Na elke sessie: afgebroken, zelf vastgelopen (ESCALATIE), of buiten het werkpakket gewerkt? Dan geen gates.
  const naSessie = async (oc) => {
    if (oc.timedOut) return { reden: "timeout" };
    const melding = escalatie(oc.stdout);
    if (melding) return { reden: "agent", melding };
    if (pakket) {
      const status = (await runner("git", ["status", "--porcelain", "-z", "--untracked-files=all"], { cwd: worktree })).stdout;
      const buiten = buitenWerkpakket(status, pakket);
      if (buiten.length) return { reden: "buiten-scope", buitenScope: buiten };
    }
    return undefined;
  };

  let herkansingen = 0;
  let gate = { groen: false, uitvoer: "" };
  let ronde = 0;
  let stop = await naSessie(await vraag(opdracht(issue, issueData, pakket), timeouts.sessieMs));
  while (!stop) {
    gate = await gates(++ronde);
    if (gate.groen) break;
    if (gate.timeout) stop = { reden: "timeout" };
    else if (herkansingen >= maxHerkansingen) stop = { reden: "gates-rood" };
    else {
      herkansingen++;
      const status = (await runner("git", ["status", "--short"], { cwd: worktree })).stdout;
      const diff = (await runner("git", ["diff"], { cwd: worktree })).stdout;
      stop = await naSessie(await vraag(herkansing({ issue, issueData, pakket, gate, status, diff }), herkansingMs));
    }
  }
  const reden = stop?.reden;
  if (stop?.melding) meld(`escalatie door OpenCode: ${stop.melding}`);
  if (stop?.buitenScope) meld(`buiten het werkpakket gewijzigd: ${stop.buitenScope.join(", ")}`);

  const uitkomst = gate.groen ? "klaar-voor-review" : "geescaleerd";
  meld(`uitkomst ${uitkomst}${reden ? ` (${reden})` : ""}`);
  schrijfRegel(
    {
      tijdstip: start.toISOString(),
      issue,
      bron: "opencode",
      model,
      effort,
      ...(variant ? { variant } : {}),
      tokens,
      geschat,
      duurSeconden: Math.round((nu() - start) / 1000),
      gates: gate.groen ? "groen" : ronde === 0 ? "niet-gedraaid" : "rood",
      herkansingen,
      uitkomst,
      ...(reden ? { reden } : {}),
    },
    logPad,
  );
  return { uitkomst, reden, melding: stop?.melding, buitenScope: stop?.buitenScope, branch, worktree, herkansingen, model, effort, voortgang, gateUitvoer: gate.uitvoer, gateLog: gate.log };
}

// Na het einde van het proces wacht de runner hooguit zo lang op het sluiten van de uitvoer. Een kleinkind dat
// stdout erft (een MCP-server, een daemon) houdt die anders open, en dan wacht de run eindeloos.
const NALOOP_MS = 3000;
const lopend = new Set();

/** Stopt een proces met al zijn kinderen: onder Windows met taskkill /T, elders via de eigen procesgroep. */
function stopBoom(pid) {
  if (process.platform === "win32") {
    spawnSync("taskkill", ["/pid", String(pid), "/T", "/F"], { stdio: "ignore" });
  } else {
    try {
      process.kill(-pid, "SIGKILL");
    } catch {
      // de groep bestaat al niet meer
    }
  }
}

/**
 * Echte runner: stdin krijgt invoer en gaat dan dicht, of is meteen dicht (anders wacht `opencode run` op invoer);
 * uitvoer opgevangen en, met uitvoerPad, direct meegeschreven naar een bestand. Met timeoutMs stopt hij het proces en zijn kinderen en meldt hij timedOut (pilot
 * #900 hing anderhalf uur in een gate zonder dat er uitvoer of een einde kwam).
 */
export function procesRunner(cmd, args, { cwd, env, timeoutMs, uitvoerPad, invoer } = {}) {
  return new Promise((resolve, reject) => {
    const child = spawn(cmd, args, {
      cwd,
      env: env ?? process.env,
      stdio: [invoer === undefined ? "ignore" : "pipe", "pipe", "pipe"],
      detached: process.platform !== "win32",
    });
    lopend.add(child.pid);
    if (invoer !== undefined) {
      // Een proces dat stdin niet leest of eerder stopt, geeft EPIPE; dat is geen fout van de run.
      child.stdin.on("error", () => {});
      child.stdin.end(invoer, "utf8");
    }
    const bestand = uitvoerPad ? createWriteStream(uitvoerPad, { flags: "a" }) : null;
    let stdout = "";
    let stderr = "";
    let timedOut = false;
    let klaar = false;
    child.stdout.setEncoding("utf8").on("data", (d) => ((stdout += d), bestand?.write(d)));
    child.stderr.setEncoding("utf8").on("data", (d) => ((stderr += d), bestand?.write(d)));
    const timer = timeoutMs
      ? setTimeout(() => {
          timedOut = true;
          stopBoom(child.pid);
        }, timeoutMs)
      : undefined;
    let naloop;
    const afronden = (status) => {
      if (klaar) return;
      klaar = true;
      clearTimeout(timer);
      clearTimeout(naloop);
      lopend.delete(child.pid);
      child.stdout.destroy();
      child.stderr.destroy();
      // Pas na het wegschrijven van het uitvoerbestand: wie daarna het gatelog leest, ziet de volledige uitvoer.
      const uitslag = { status: timedOut ? null : status, stdout, stderr, timedOut };
      if (bestand) bestand.end(() => resolve(uitslag));
      else resolve(uitslag);
    };
    child.on("error", (e) => {
      if (klaar) return;
      klaar = true;
      clearTimeout(timer);
      lopend.delete(child.pid);
      bestand?.end();
      reject(new Error(`${cmd} kon niet starten: ${e.message}`));
    });
    child.on("exit", (status) => {
      // Het proces is klaar: de timeout geldt niet meer, ook niet tijdens de naloop.
      clearTimeout(timer);
      naloop = setTimeout(() => afronden(status), NALOOP_MS);
    });
    child.on("close", (status) => afronden(status));
  });
}

/** Ctrl+C stopt ook de lopende processen met hun kinderen (die buiten Windows een eigen procesgroep hebben). */
function stopAlles() {
  for (const pid of lopend) stopBoom(pid);
  for (const lock of locks) rmSync(lock, { force: true });
  process.exit(130);
}

const GEBRUIK =
  "Gebruik: mise run agent:uitbesteden -- <issue> [--rol bouwen|mechanisch] [--model <id>] [--effort minimal|low|medium|high] [--werkpakket <pad.json>] [--variant <naam>] [--basis <branch>] [--herkansingen 0|1|2]\n" +
  "  Model en effort per rol komen uit LLM_MODEL_<ROL> en LLM_EFFORT_<ROL> in ~/.config/nl-portal/llm.env; de opties gaan voor.\n" +
  "  --basis: branch op origin waarvan voorcontrole en worktree komen; standaard main, binnen een epic de integratiebranch.\n" +
  "  Een werkpakket (JSON: opdracht, bestanden, buitenScope, acceptatie, gerichteTest) vervangt de issuetekst en begrenst de bestanden.";

if (process.argv[1]?.endsWith("uitbesteden.mjs")) {
  const args = process.argv.slice(2);
  const issue = Number(args[0]);
  const optie = (naam) => {
    const i = args.indexOf(naam);
    return i >= 0 ? (args[i + 1] ?? "") : undefined;
  };
  const model = optie("--model");
  const rol = optie("--rol") ?? "bouwen";
  const effort = optie("--effort");
  const werkpakketPad = optie("--werkpakket");
  const variant = optie("--variant");
  const basis = optie("--basis");
  const herkansingenTekst = optie("--herkansingen");
  const herkansingen = herkansingenTekst === undefined ? undefined : Number(herkansingenTekst);
  if (!Number.isInteger(issue) || issue <= 0 || [model, rol, effort, werkpakketPad, variant, basis, herkansingenTekst].includes("")) {
    console.error(GEBRUIK);
    process.exit(2);
  }
  process.on("SIGINT", stopAlles);
  try {
    const werkpakket = werkpakketPad ? JSON.parse(readFileSync(werkpakketPad, "utf8")) : undefined;
    const r = await besteedUit({ issue, rol, model, effort, werkpakket, variant, basis, herkansingen, runner: procesRunner, toon: (regel) => console.log(regel) });
    console.log(`Uitkomst: ${r.uitkomst} na ${r.herkansingen} herkansing(en), model ${r.model}, effort ${r.effort}`);
    console.log(`Worktree:  ${r.worktree}`);
    console.log(`Branch:    ${r.branch}`);
    console.log(`Voortgang: ${r.voortgang}`);
    if (r.uitkomst === "klaar-voor-review") {
      console.log("Volgende stap: review de diff (git -C <worktree> diff), daarna commit en PR.");
    } else {
      if (r.melding) console.log(`Geëscaleerd door OpenCode: ${r.melding}`);
      else if (r.buitenScope) console.log(`Geëscaleerd: buiten het werkpakket gewijzigd: ${r.buitenScope.join(", ")}`);
      else {
        console.log(`Geëscaleerd (${r.reden}); laatste gate-uitvoer:\n${r.gateUitvoer}`);
        if (r.gateLog) console.log(`Volledig gatelog: ${r.gateLog}\nKleine restfout? Laat een Haiku- of Sonnet-subagent hem in de worktree herstellen (rework).`);
      }
      process.exitCode = 1;
    }
  } catch (e) {
    console.error(e.message);
    process.exitCode = 1;
  }
}
