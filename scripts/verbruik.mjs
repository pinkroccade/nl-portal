#!/usr/bin/env node
// Verbruikslog van uitbesteed werk (#909): lezen, samenvatten en een Claude-regel toevoegen.
// Het log staat buiten de repo (~/.local/state/nl-portal/llm-verbruik.jsonl), één JSON-regel per run.
// Euro's worden pas hier berekend, uit mise-tasks/agent/prijzen.json, zodat oude regels kloppen als prijzen wijzigen.

import { appendFileSync, existsSync, mkdirSync, readFileSync } from "node:fs";
import { homedir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const MILJOEN = 1_000_000;
const PRIJZEN = fileURLToPath(new URL("../mise-tasks/agent/prijzen.json", import.meta.url));

/** Pad van het verbruikslog; NL_PORTAL_VERBRUIKSLOG overschrijft het (tests). */
export function logPad(env = process.env) {
  return env.NL_PORTAL_VERBRUIKSLOG || join(homedir(), ".local", "state", "nl-portal", "llm-verbruik.jsonl");
}

/** Voegt één regel toe aan het log en maakt de map aan als die ontbreekt. */
export function schrijfRegel(regel, pad = logPad()) {
  mkdirSync(dirname(pad), { recursive: true });
  appendFileSync(pad, JSON.stringify(regel) + "\n");
}

function leegTotaal() {
  return { runs: 0, tokens: { input: 0, output: 0, cached: 0 }, euro: 0 };
}

function kosten(model, tokens, prijzen) {
  const p = prijzen.modellen?.[model];
  if (!p) return null;
  return ((tokens.input ?? 0) * p.input + (tokens.output ?? 0) * p.output + (tokens.cached ?? 0) * p.cached) / MILJOEN;
}

function telOp(totaal, r, euro) {
  totaal.runs += 1;
  for (const k of ["input", "output", "cached"]) totaal.tokens[k] += r.tokens[k] ?? 0;
  if (euro === null) totaal.euro = null;
  else if (totaal.euro !== null) totaal.euro = Math.round((totaal.euro + euro) * 100) / 100;
}

export function samenvatten(regels, prijzen, { sinds } = {}) {
  const rapport = { perDag: {}, perModel: {}, perIssue: {}, perBron: {} };
  for (const r of regels) {
    const dag = r.tijdstip.slice(0, 10);
    if (sinds && dag < sinds) continue;
    const euro = kosten(r.model, r.tokens, prijzen);
    for (const [veld, sleutel] of [
      ["perDag", dag],
      ["perModel", r.model],
      ["perIssue", String(r.issue)],
      ["perBron", r.bron],
    ]) {
      rapport[veld][sleutel] ??= leegTotaal();
      telOp(rapport[veld][sleutel], r, euro);
    }
  }
  return rapport;
}

function euroTekst(euro) {
  return euro === null ? "prijs onbekend" : `€ ${euro.toFixed(2)}`;
}

function tokenTekst(t) {
  return `in ${t.input.toLocaleString("nl-NL")}, uit ${t.output.toLocaleString("nl-NL")}, cached ${t.cached.toLocaleString("nl-NL")}`;
}

export function formatteer(rapport) {
  const kopjes = { perDag: "Per dag", perModel: "Per model", perIssue: "Per issue", perBron: "Per bron" };
  const delen = [];
  for (const [veld, kop] of Object.entries(kopjes)) {
    delen.push(`== ${kop} ==`);
    for (const [sleutel, t] of Object.entries(rapport[veld]).sort(([a], [b]) => a.localeCompare(b))) {
      delen.push(`  ${sleutel}: ${t.runs} run(s), ${tokenTekst(t.tokens)}, ${euroTekst(t.euro)}`);
    }
  }
  return delen.join("\n");
}

function isGeldig(r) {
  return (
    r !== null &&
    typeof r === "object" &&
    typeof r.tijdstip === "string" &&
    typeof r.model === "string" &&
    typeof r.bron === "string" &&
    r.issue !== undefined &&
    typeof r.tokens === "object" &&
    r.tokens !== null
  );
}

export function leesLog(tekst) {
  const regels = [];
  const fouten = [];
  (tekst ?? "").split(/\r?\n/).forEach((lijn, i) => {
    if (!lijn.trim()) return;
    try {
      const r = JSON.parse(lijn);
      if (isGeldig(r)) regels.push(r);
      else fouten.push({ regel: i + 1, reden: "velden ontbreken" });
    } catch {
      fouten.push({ regel: i + 1, reden: "geen geldige JSON" });
    }
  });
  return { regels, fouten };
}

const GEBRUIK_CLAUDE = "Gebruik: mise run agent:verbruik-claude -- <issue> <model> <input-tokens> <output-tokens>";

function claude([issue, model, input, output]) {
  const getallen = [issue, input, output].map(Number);
  if (!model || getallen.some((n) => !Number.isInteger(n) || n < 0)) {
    console.error(GEBRUIK_CLAUDE);
    return 1;
  }
  schrijfRegel({
    tijdstip: new Date().toISOString(),
    issue: getallen[0],
    bron: "claude",
    model,
    tokens: { input: getallen[1], output: getallen[2], cached: 0 },
    geschat: true,
  });
  console.log(`Claude-regel voor issue ${issue} toegevoegd aan ${logPad()}`);
  return 0;
}

function rapporteer(args) {
  const i = args.indexOf("--sinds");
  const sinds = i >= 0 ? args[i + 1] : undefined;
  const pad = logPad();
  const { regels, fouten } = leesLog(existsSync(pad) ? readFileSync(pad, "utf8") : "");
  for (const f of fouten) console.error(`Regel ${f.regel} overgeslagen: ${f.reden}`);
  if (regels.length === 0) {
    console.log(`Nog geen verbruik gelogd (${pad}).`);
    return 0;
  }
  const prijzen = JSON.parse(readFileSync(PRIJZEN, "utf8"));
  console.log(formatteer(samenvatten(regels, prijzen, { sinds })));
  console.log(`\nEuro's zijn een schatting op basis van ${PRIJZEN} (lijstprijzen; je contracttarief kan afwijken).`);
  return 0;
}

if (process.argv[1]?.endsWith("verbruik.mjs")) {
  const [eerste, ...rest] = process.argv.slice(2);
  process.exitCode = eerste === "claude" ? claude(rest) : rapporteer(process.argv.slice(2));
}
