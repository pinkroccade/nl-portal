#!/usr/bin/env node
// Faalt als een gepinde action (uses: owner/repo@sha) in .github/workflows of .github/actions op een verouderde
// runtime draait (`using: node20` of ouder). GitHub zet oude runtimes uit; zo valt het in CI op vóór dat gebeurt.
// Haalt per action de action.yml op via de GitHub-API (token uit GITHUB_TOKEN/GH_TOKEN, anders `gh auth token`).
// Een netwerk- of API-fout is een fout, nooit een stille pass. Onderdeel van `mise run workflows:lint`.
// Usage: node scripts/check-actions-runtime.mjs [--root <repo-root>]

import { execFileSync } from "node:child_process";
import { readdirSync, readFileSync, statSync } from "node:fs";
import { join, relative, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const USES_REGEL = /^\s*(?:-\s+)?uses:\s*(?:"([^"]+)"|'([^']+)'|([^\s#]+))/;

export function verzamelUses(yaml) {
  const gevonden = [];
  for (const regel of yaml.split(/\r?\n/)) {
    const m = USES_REGEL.exec(regel);
    if (m) gevonden.push(m[1] ?? m[2] ?? m[3]);
  }
  return gevonden;
}

// Alleen actions uit een repo (owner/repo[/pad]@ref); lokale actions, docker-images en reusable workflows niet.
export function parseUses(uses) {
  const m = /^([\w.-]+)\/([\w.-]+)((?:\/[\w.\-/]+)?)@(\S+)$/.exec(uses);
  if (!m || /\.ya?ml$/.test(m[3])) return null;
  // Geen pad-traversal: owner, repo en elk padsegment moeten een echte naam zijn (geen leeg, "." of "..").
  const pad = m[3].replace(/^\//, "");
  const segmenten = [m[1], m[2], ...(pad ? pad.split("/") : [])];
  if (segmenten.some((s) => s === "" || s === "." || s === "..")) return null;
  return { owner: m[1], repo: m[2], pad, ref: m[4] };
}

export function actionRuntime(actionYml) {
  // Blokstijl (`runs:` met optioneel commentaar, daarna ingesprongen regels) of flowstijl (`runs: { using: ... }`).
  const blok = /^runs:[ \t]*(?:#.*)?\r?\n((?:[ \t]+.*\r?\n?|[ \t]*\r?\n)*)/m.exec(actionYml);
  if (blok) return /^[ \t]+using:\s*["']?([\w.-]+)["']?/m.exec(blok[1])?.[1] ?? null;
  const flow = /^runs:[ \t]*\{([^}]*)\}/m.exec(actionYml);
  if (flow) return /(?:^|[{,\s])using:\s*["']?([\w.-]+)["']?/.exec(flow[1])?.[1] ?? null;
  return null;
}

export function isVerouderdeRuntime(runtime) {
  const m = /^node(\d+)$/.exec(runtime ?? "");
  return m !== null && Number(m[1]) <= 20;
}

function yamlBestanden(map) {
  const uit = [];
  const loop = (dir) => {
    let namen;
    try {
      namen = readdirSync(dir);
    } catch (fout) {
      // Een ontbrekende map onder .github is normaal (bijv. geen .github/actions; de root zelf is al gecontroleerd).
      if (fout.code === "ENOENT") return;
      throw new Error(`map ${dir} niet leesbaar: ${fout.message}`);
    }
    for (const naam of namen) {
      const pad = join(dir, naam);
      if (statSync(pad).isDirectory()) loop(pad);
      else if (/\.ya?ml$/.test(naam)) uit.push(pad);
    }
  };
  loop(map);
  return uit;
}

export async function checkActionsRuntime(root, haalActionYml) {
  try {
    if (!statSync(root).isDirectory()) throw new Error("geen map");
  } catch (fout) {
    throw new Error(`root ${root} niet leesbaar: ${fout.message}`);
  }
  const perAction = new Map();
  for (const bestand of [...yamlBestanden(join(root, ".github/workflows")), ...yamlBestanden(join(root, ".github/actions"))]) {
    const rel = relative(root, bestand).split("\\").join("/");
    for (const uses of verzamelUses(readFileSync(bestand, "utf8"))) {
      const actie = parseUses(uses);
      if (!actie) continue;
      const sleutel = `${[actie.owner, actie.repo, actie.pad].filter(Boolean).join("/")}@${actie.ref}`;
      const item = perAction.get(sleutel) ?? { actie, bestanden: new Set() };
      item.bestanden.add(rel);
      perAction.set(sleutel, item);
    }
  }
  if (perAction.size === 0) {
    throw new Error(`geen gepinde actions gevonden onder ${root}/.github (verkeerde --root?)`);
  }
  const verouderd = [];
  for (const [sleutel, { actie, bestanden }] of perAction) {
    let yaml;
    try {
      yaml = await haalActionYml(actie);
    } catch (fout) {
      throw new Error(`action.yml van ${sleutel} niet op te halen: ${fout.message}`);
    }
    const runtime = actionRuntime(yaml ?? "");
    if (runtime === null) throw new Error(`action.yml van ${sleutel} bevat geen runs.using (onleesbaar of onverwachte opmaak)`);
    if (isVerouderdeRuntime(runtime)) {
      verouderd.push({ action: sleutel.split("@")[0], ref: actie.ref, runtime, bestanden: [...bestanden].sort() });
    }
  }
  verouderd.sort((a, b) => a.action.localeCompare(b.action));
  return { gecontroleerd: perAction.size, verouderd };
}

function token() {
  const uitEnv = process.env.GITHUB_TOKEN || process.env.GH_TOKEN;
  if (uitEnv) return uitEnv;
  try {
    return execFileSync("gh", ["auth", "token"], { encoding: "utf8", stdio: ["ignore", "pipe", "ignore"] }).trim();
  } catch {
    return "";
  }
}

const MAX_POGINGEN = 3;
const slaapEcht = (ms) => new Promise((klaar) => setTimeout(klaar, ms));
const isTijdelijk = (status) => status === 403 || status === 429 || status >= 500;
const codeer = (pad) => pad.split("/").map(encodeURIComponent).join("/");

// `slaap` is injecteerbaar zodat de test de backoff (1s, 2s) niet echt afwacht.
export function githubHaler(tok, slaap = slaapEcht) {
  return async ({ owner, repo, pad, ref }) => {
    const headers = { Accept: "application/vnd.github.raw+json", "User-Agent": "nl-portal-workflows-lint" };
    if (tok) headers.Authorization = `Bearer ${tok}`;
    let laatste = "";
    for (const naam of ["action.yml", "action.yaml"]) {
      const bestand = [pad, naam].filter(Boolean).join("/");
      const url = `https://api.github.com/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/contents/${codeer(bestand)}?ref=${encodeURIComponent(ref)}`;
      let status = 0;
      for (let poging = 1; poging <= MAX_POGINGEN; poging++) {
        const antwoord = await fetch(url, { headers, signal: AbortSignal.timeout(20000) });
        if (antwoord.ok) return antwoord.text();
        status = antwoord.status;
        if (!isTijdelijk(status) || poging === MAX_POGINGEN) break;
        await slaap(1000 * 2 ** (poging - 1));
      }
      laatste = `HTTP ${status} voor ${bestand}${tok ? "" : " (zonder token; zet GITHUB_TOKEN of draai gh auth login)"}`;
      if (status !== 404) break;
    }
    throw new Error(laatste);
  };
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const i = process.argv.indexOf("--root");
  const root = i >= 0 ? resolve(process.argv[i + 1]) : resolve(fileURLToPath(new URL("..", import.meta.url)));
  try {
    const { gecontroleerd, verouderd } = await checkActionsRuntime(root, githubHaler(token()));
    if (verouderd.length > 0) {
      const regels = verouderd.map((v) => `- ${v.action} (${v.runtime}) in ${v.bestanden.join(", ")}`);
      console.error(`Actions op een verouderde runtime (node20 of ouder):\n${regels.join("\n")}`);
      process.exit(1);
    }
    console.log(`Alle ${gecontroleerd} gepinde actions draaien op node22 of nieuwer (of composite/docker).`);
  } catch (fout) {
    console.error(`Controle op action-runtimes mislukt: ${fout.message}`);
    process.exit(1);
  }
}
