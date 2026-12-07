#!/usr/bin/env node
/*
 * Copyright 2026 PinkRoccade Local Government B.V.
 *
 * Licensed under EUPL, Version 1.2 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
// `mise run project:indelen` (#984): vult Thema, Onderdeel, Fase en Risico in het GitHub-project
// "NL Portal overzicht per onderdeel" (org pinkroccade, project 5) voor items zonder Thema.
// Standaard een dry-run; met --schrijf zet het de waarden. Elke gh-aanroep gaat via `gh(args)`,
// zodat de test een nep-gh kan meegeven.

import { execFileSync } from "node:child_process";
import { indeel, themaVan } from "./project-indelen-regels.mjs";

const EIGENAAR = "pinkroccade";
const PROJECT = "5";
/**
 * Projectveld -> sleutel in het resultaat van `indeel` (en in de item-list van gh), in schrijfvolgorde.
 * Thema staat bewust laatst: een item zonder Thema geldt als nog niet ingedeeld, dus een fout halverwege
 * een schrijfbeurt laat het item opnieuw in aanmerking komen in plaats van het voorgoed te vergrendelen.
 */
const VELDEN = { Onderdeel: "onderdeel", Fase: "fase", Risico: "risico", Thema: "thema" };
/** gh geeft de lijst als één JSON-document; de standaard maxBuffer van 1 MiB is voor honderden items te krap. */
const MAX_BUFFER = 64 * 1024 * 1024;
/** Het aantal items dat `gh project item-list` per aanroep ophaalt; meer items in het project is een fout. */
const LIMIET = 1000;

/** De ene plek waar gh wordt aangeroepen; de test geeft een nep-gh mee in plaats van deze. */
export function gh(args) {
  return execFileSync("gh", args, { encoding: "utf8", maxBuffer: MAX_BUFFER });
}

// Per issue: de gegevens waarop de regels worden toegepast: state, labels en de ouder van een sub-issue.
// De veldwaarden van het project-item komen uit de item-list zelf.
const ISSUE_QUERY = `query($eigenaar: String!, $naam: String!, $nummer: Int!) {
  repository(owner: $eigenaar, name: $naam) {
    issue(number: $nummer) {
      state
      labels(first: 100) {
        nodes {
          name
        }
      }
      parent {
        number
      }
    }
  }
}`;

const PROJECT_ID_QUERY = `query($eigenaar: String!, $nummer: Int!) {
  organization(login: $eigenaar) {
    projectV2(number: $nummer) {
      id
    }
  }
}`;

/** Het issue-nummer van een project-item: uit `content.number`, anders uit `content.url`. */
function itemNummer(item) {
  if (typeof item.content?.number === "number") return item.content.number;
  return Number(/\/(?:issues|pull)\/(\d+)/.exec(item.content?.url ?? "")?.[1]) || null;
}

/** De repository van een item als `[eigenaar, naam]`: `content.repository` (`owner/name`), anders `content.url`. */
function itemRepository(item) {
  const delen = /^([^/]+)\/([^/]+)$/.exec(item.content?.repository ?? "");
  if (delen) return [delen[1], delen[2]];
  const url = /^https:\/\/github\.com\/([^/]+)\/([^/]+)\//.exec(item.content?.url ?? "");
  return url ? [url[1], url[2]] : null;
}

/** De waarden die al op het project-item staan (de item-list geeft ze als `thema`, `onderdeel`, `fase`, `risico`). */
function bestaandeWaarden(item) {
  const waarden = {};
  for (const sleutel of Object.values(VELDEN)) {
    waarden[sleutel] = typeof item[sleutel] === "string" && item[sleutel] !== "" ? item[sleutel] : null;
  }
  return waarden;
}

/** Zoekt per veld de optie-id bij een waarde; een onbekende veld- of optienaam is een fout. */
function optieIds(fields, plan) {
  const opties = new Map();
  for (const veld of fields) {
    for (const optie of veld.options ?? []) opties.set(`${veld.name}|${optie.name}`, optie.id);
  }
  const veldIds = new Map(fields.map((veld) => [veld.name, veld.id]));
  const ids = new Map();
  for (const { waarden } of plan) {
    for (const [veld, sleutel] of Object.entries(VELDEN)) {
      const naam = waarden[sleutel];
      if (naam === undefined) continue;
      const veldId = veldIds.get(veld);
      if (veldId === undefined) {
        throw new Error(`Onbekende veld "${veld}" in project ${PROJECT}; voeg het veld toe aan het project.`);
      }
      const optieId = opties.get(`${veld}|${naam}`);
      if (optieId === undefined) {
        throw new Error(
          `Onbekende optie "${naam}" voor veld "${veld}" in project ${PROJECT}; ` +
            "voeg de optie toe aan het project of pas de regel aan in scripts/project-indelen-regels.mjs.",
        );
      }
      ids.set(`${veld}|${naam}`, { veldId, optieId });
    }
  }
  return ids;
}

/**
 * Doorloopt de items van het project en toont per item de indeling (of waarom het is overgeslagen);
 * met `schrijf` zet het de waarden daarna. Een item met een Thema, een gesloten issue of iets anders
 * dan een issue wordt nooit gewijzigd, en een veld dat al een waarde heeft wordt nooit overschreven.
 */
export function projectIndelen({ gh: ghAanroep = gh, schrijf = false, log = console.log }) {
  const totaal = JSON.parse(ghAanroep(["project", "view", PROJECT, "--owner", EIGENAAR, "--format", "json"])).items
    ?.totalCount;
  const { items } = JSON.parse(
    ghAanroep(["project", "item-list", PROJECT, "--owner", EIGENAAR, "--format", "json", "-L", String(LIMIET)]),
  );
  if (typeof totaal === "number" && totaal > items.length) {
    throw new Error(
      `Project ${PROJECT} heeft ${totaal} items maar er zijn er ${items.length} opgehaald; ` +
        "verhoog de limiet in scripts/project-indelen.mjs bewust voordat je indeelt.",
    );
  }

  // Per `eigenaar/naam#nummer`: het project-item, de bestaande veldwaarden en de issue-gegevens.
  const perIssue = new Map();
  for (const item of items) {
    const nummer = itemNummer(item);
    const repository = itemRepository(item);
    const titel = item.title ?? "";
    if (nummer === null || repository === null) {
      log(`- ${titel} -> overgeslagen: geen nummer of repository bekend`);
      continue;
    }
    const repositorySleutel = `${repository[0]}/${repository[1]}`;
    const sleutel = `${repositorySleutel}#${nummer}`;
    if (item.content?.type !== "Issue") {
      log(`${sleutel} ${titel} -> overgeslagen: geen issue (${item.content?.type ?? "onbekend type"})`);
      continue;
    }
    const antwoord = JSON.parse(
      ghAanroep([
        "api",
        "graphql",
        "-f",
        `query=${ISSUE_QUERY}`,
        "-f",
        `eigenaar=${repository[0]}`,
        "-f",
        `naam=${repository[1]}`,
        "-F",
        `nummer=${nummer}`,
      ]),
    );
    const issue = antwoord.data?.repository?.issue ?? null;
    if (issue === null) {
      log(`${sleutel} ${titel} -> overgeslagen: issue niet gevonden`);
      continue;
    }
    perIssue.set(sleutel, {
      repositorySleutel,
      itemId: item.id,
      titel,
      bestaand: bestaandeWaarden(item),
      gesloten: issue.state === "CLOSED",
      labels: (issue.labels?.nodes ?? []).map((label) => label.name),
      ouder: issue.parent?.number ?? null,
    });
  }

  // Wat een kind van een ouder erft: de werkelijke waarden op het ouder-item, met de regels op de ouder
  // alleen als terugval voor een leeg veld. Onthoud het resultaat zodat een keten van sub-issues elke
  // ouder maar één keer berekent; een cyclus in de ouder-relatie stopt.
  const berekend = new Map();
  const inBehandeling = new Set();
  function afgeleid(sleutel) {
    if (berekend.has(sleutel)) return berekend.get(sleutel);
    if (inBehandeling.has(sleutel)) return null;
    inBehandeling.add(sleutel);
    const huidig = perIssue.get(sleutel);
    const ouderSleutel = huidig.ouder !== null ? `${huidig.repositorySleutel}#${huidig.ouder}` : null;
    const ouder = ouderSleutel !== null && perIssue.has(ouderSleutel) ? ouderWaarden(ouderSleutel) : null;
    const waarden = indeel({ titel: huidig.titel, labels: huidig.labels, ouder });
    inBehandeling.delete(sleutel);
    berekend.set(sleutel, waarden);
    return waarden;
  }
  function ouderWaarden(sleutel) {
    const terugval = afgeleid(sleutel);
    if (terugval === null) return null;
    const { bestaand } = perIssue.get(sleutel);
    return { onderdeel: bestaand.onderdeel ?? terugval.onderdeel, fase: bestaand.fase ?? terugval.fase };
  }

  const plan = [];
  for (const [sleutel, huidig] of perIssue) {
    const kop = `${sleutel} ${huidig.titel}`;
    if (huidig.bestaand.thema !== null) {
      log(`${kop} -> overgeslagen: Thema staat al ingesteld (${huidig.bestaand.thema})`);
      continue;
    }
    if (huidig.gesloten) {
      log(`${kop} -> overgeslagen: issue is gesloten`);
      continue;
    }
    const afgeleidWaarden = afgeleid(sleutel);
    // Een veld dat al een waarde heeft blijft ongemoeid; Thema volgt het onderdeel dat uiteindelijk geldt.
    const waarden = { ...afgeleidWaarden };
    for (const veld of ["onderdeel", "fase", "risico"]) {
      if (huidig.bestaand[veld] !== null) waarden[veld] = undefined;
    }
    const onderdeel = huidig.bestaand.onderdeel ?? afgeleidWaarden.onderdeel;
    waarden.thema = onderdeel === undefined ? undefined : themaVan(onderdeel);
    const toon = (veld) => waarden[veld] ?? (huidig.bestaand[veld] === null ? "-" : `(${huidig.bestaand[veld]})`);
    log(`${kop} -> ${toon("thema")} / ${toon("onderdeel")} / ${toon("fase")} / ${toon("risico")}`);
    plan.push({ itemId: huidig.itemId, waarden });
  }

  const { fields } = JSON.parse(
    ghAanroep(["project", "field-list", PROJECT, "--owner", EIGENAAR, "--format", "json"]),
  );
  const ids = optieIds(fields, plan);

  if (!schrijf) {
    log(`\nDry-run: ${plan.length} item(s) ingedeeld, niets gewijzigd. Voeg -- --schrijf toe om de waarden te zetten.`);
    return plan;
  }

  const projectId = JSON.parse(
    ghAanroep([
      "api",
      "graphql",
      "-f",
      `query=${PROJECT_ID_QUERY}`,
      "-f",
      `eigenaar=${EIGENAAR}`,
      "-F",
      `nummer=${PROJECT}`,
    ]),
  ).data.organization.projectV2.id;
  for (const { itemId, waarden } of plan) {
    // VELDEN eindigt op Thema: dat veld gaat per item als laatste.
    for (const [veld, sleutel] of Object.entries(VELDEN)) {
      const naam = waarden[sleutel];
      if (naam === undefined) continue;
      const { veldId, optieId } = ids.get(`${veld}|${naam}`);
      ghAanroep([
        "project",
        "item-edit",
        "--id",
        itemId,
        "--project-id",
        projectId,
        "--field-id",
        veldId,
        "--single-select-option-id",
        optieId,
      ]);
    }
  }
  log(`\n${plan.length} item(s) ingedeeld en geschreven.`);
  return plan;
}

if (process.argv[1]?.endsWith("project-indelen.mjs")) {
  try {
    projectIndelen({ gh, schrijf: process.argv.includes("--schrijf") });
  } catch (fout) {
    console.error(`project:indelen: ${fout.message}`);
    process.exitCode = 1;
  }
}
