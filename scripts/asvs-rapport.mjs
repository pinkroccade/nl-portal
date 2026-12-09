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
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
// `mise run compliance:asvs-bijwerken` (#1061): rendert het ASVS-rapport
// (site/compliance/asvs-5-verificatierapport-bff.md) en het aantallenbestand
// (docs/asvs-bff-aantallen.json) uit het databestand docs/asvs-bff.json.
// Standaard een dry-run; met --schrijf schrijft het beide bestanden. Met --bord <nummer> worden de
// open draft-items van het privébord (een GitHub-project van pinkroccade) als aantal meegenomen.
// Elke gh-aanroep gaat via `gh(args)`, zodat de test een nep-gh kan meegeven.
//
// Grens publiek/privé (ADR 0008): van het privébord komen alleen aantallen de repo in. De CLI
// reduceert een draft-item tot ernst en hoofdstuk vóór het richting `renderRapport` gaat; titel,
// beschrijving en locatie van een draft-item verlaten de CLI nooit.
// Werkwijze: site/development/workflows/asvs-rapport-bijwerken.md

import { execFileSync } from "node:child_process";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const EIGENAAR = "pinkroccade";
const REPOSITORY = `${EIGENAAR}/nl-portal`;
/** Het aantal items dat `gh project item-list` per aanroep ophaalt; meer items in het project is een fout. */
const LIMIET = 1000;
/** gh geeft de lijst als één JSON-document; de standaard maxBuffer van 1 MiB is voor honderden items te krap. */
const MAX_BUFFER = 64 * 1024 * 1024;

const DATABESTAND = "docs/asvs-bff.json";
const AANTALLENBESTAND = "docs/asvs-bff-aantallen.json";
const PAGINA = "site/compliance/asvs-5-verificatierapport-bff.md";

/**
 * Projectveld -> sleutel op een item in de uitvoer van `gh project item-list` (de veldnaam met een
 * kleine letter), zoals `VELDEN` in project-indelen.mjs. Het bord heeft de enkelkeuzevelden
 * Ernst (kritiek, hoog, midden, laag) en Hoofdstuk (V2, V3, ...); staat daar een andere naam of
 * optie in, dan telt het item als onbekend en meldt de CLI dat.
 */
const VELDEN = { Ernst: "ernst", Hoofdstuk: "hoofdstuk" };

export const STATUSSEN = [
  "voldoet",
  "gedeeltelijk",
  "voldoet-niet",
  "niet-van-toepassing",
  "niet-geverifieerd",
  "te-herbeoordelen",
];
export const ERNSTEN = ["kritiek", "hoog", "midden", "laag"];
/** De waarde voor een ernst of hoofdstuk die niet bij de afgesproken waarden hoort; telt nooit als nul weg. */
const ONBEKEND = "onbekend";
/** Een gesloten issue zet alleen deze statussen op "te-herbeoordelen"; "voldoet" wordt nooit afgeleid. */
const HERBEORDELEN_VAN = ["voldoet-niet", "gedeeltelijk", "niet-geverifieerd"];

const STATUSLABEL = {
  voldoet: "Voldoet",
  gedeeltelijk: "Voldoet gedeeltelijk",
  "voldoet-niet": "Voldoet niet",
  "niet-van-toepassing": "Niet van toepassing",
  "niet-geverifieerd": "Niet geverifieerd",
  "te-herbeoordelen": "Te herbeoordelen",
};
const ERNSTLABEL = { kritiek: "Kritiek", hoog: "Hoog", midden: "Midden", laag: "Laag", onbekend: "Onbekend" };

const DATUM = /^\d{4}-\d{2}-\d{2}$/;
const HOOFDSTUK = /^V\d+$/;

// --- Het databestand en het bord: toegestane waarden ---

function tekst(waarde, naam, waar) {
  if (typeof waarde !== "string" || waarde === "") throw new Error(`${waar}: ${naam} ontbreekt of is geen tekst`);
  return waarde;
}

function datum(waarde, naam, waar) {
  if (typeof waarde !== "string" || !DATUM.test(waarde)) {
    throw new Error(`${waar}: ${naam} "${waarde}" is geen datum in de vorm JJJJ-MM-DD`);
  }
  return waarde;
}

function eenVan(waarde, toegestaan, naam, waar) {
  if (!toegestaan.includes(waarde)) {
    throw new Error(`${waar}: onbekende ${naam} "${waarde}" (verwacht: ${toegestaan.join(" | ")})`);
  }
  return waarde;
}

/** Controleert het databestand op de afgesproken vorm, zodat een typfout niet stilletjes een verkeerd rapport geeft. */
function valideer(data) {
  const { stand, eisen } = data ?? {};
  if (typeof stand !== "object" || stand === null || !Array.isArray(eisen)) {
    throw new Error(`${DATABESTAND}: verwacht een \`stand\` en een lijst \`eisen\``);
  }
  tekst(stand.tag, "tag", "stand");
  tekst(stand.commit, "commit", "stand");
  datum(stand.datum, "datum", "stand");
  const ids = new Set();
  for (const eis of eisen) {
    const waar = `eis ${eis?.id ?? "?"}`;
    tekst(eis.id, "id", waar);
    if (ids.has(eis.id)) throw new Error(`${waar}: het id staat twee keer in ${DATABESTAND}`);
    ids.add(eis.id);
    if (!HOOFDSTUK.test(eis.hoofdstuk ?? "")) {
      throw new Error(`${waar}: hoofdstuk "${eis.hoofdstuk}" is geen hoofdstuk in de vorm V10`);
    }
    if (![1, 2, 3].includes(eis.niveau)) throw new Error(`${waar}: niveau ${eis.niveau} is geen 1, 2 of 3`);
    eenVan(eis.status, STATUSSEN, "status", waar);
    datum(eis.toetsdatum, "toetsdatum", waar);
    tekst(eis.toetscommit, "toetscommit", waar);
    for (const veld of ["bewijs", "afwijking"]) {
      if (eis[veld] !== undefined) tekst(eis[veld], veld, waar);
    }
    if (eis.issue !== undefined) {
      if (!Number.isInteger(eis.issue) || eis.issue < 1) throw new Error(`${waar}: issue "${eis.issue}" is geen issuenummer`);
      if (eis.ernst === undefined) throw new Error(`${waar}: een eis met een issue heeft een ernst nodig`);
    }
    if (eis.ernst !== undefined) eenVan(eis.ernst, ERNSTEN, "ernst", waar);
  }
}

/** De draft-items van het bord: alleen ernst en hoofdstuk. De foutmelding noemt de waarde niet, die komt van het privébord. */
function valideerBord(bord) {
  if (typeof bord?.gelezen !== "boolean") throw new Error("bord: verwacht { gelezen } of { gelezen, draftItems }");
  if (!bord.gelezen) return [];
  if (!Array.isArray(bord.draftItems)) throw new Error("bord: verwacht een lijst draftItems als het bord is gelezen");
  return bord.draftItems.map((item) => {
    for (const naam of ["ernst", "hoofdstuk"]) {
      const waarde = item?.[naam];
      const geldig = naam === "ernst" ? ERNSTEN.includes(waarde) : typeof waarde === "string" && HOOFDSTUK.test(waarde);
      if (waarde !== ONBEKEND && !geldig) {
        throw new Error(`bord: geen ${naam} op een draft-item (verwacht een bekende waarde of ${ONBEKEND})`);
      }
    }
    return { ernst: item.ernst, hoofdstuk: item.hoofdstuk };
  });
}

// --- Rekenen en renderen: puur, geen netwerk- of bestandstoegang ---

/** De volgorde van hoofdstukken: numeriek (V2 vóór V10), met een onbekend hoofdstuk als laatste. */
function hoofdstukVolgorde(a, b) {
  if (a === ONBEKEND) return 1;
  if (b === ONBEKEND) return -1;
  return Number(a.slice(1)) - Number(b.slice(1));
}

/** Of het issue van een eis gesloten is; een issue zonder bekende status geldt als niet gesloten (voorzichtig). */
const isGesloten = (eis, issueStatus) => eis.issue !== undefined && issueStatus[eis.issue] === "CLOSED";

/** De status zoals het rapport haar toont: een gesloten issue zet een niet-voldane eis op te herbeoordelen. */
function effectieveStatus(eis, issueStatus) {
  return isGesloten(eis, issueStatus) && HERBEORDELEN_VAN.includes(eis.status) ? "te-herbeoordelen" : eis.status;
}

const cel = (waarde) => String(waarde ?? "").replace(/\|/g, "\\|").replace(/\r?\n/g, " ");
const leegOf = (waarde) => (waarde === undefined || waarde === "" ? "-" : cel(waarde));
const issueLink = (nummer) => `[#${nummer}](https://github.com/${REPOSITORY}/issues/${nummer})`;

/** Telt de open punten per ernst en per hoofdstuk; `null` waar het aantal niet bekend is (het bord is niet gelezen). */
function telOpenPunten(punten, eisen, bekend) {
  const tel = (sleutel, waarde) => (bekend ? punten.filter((punt) => punt[sleutel] === waarde).length : null);

  const perErnst = {};
  for (const ernst of ERNSTEN) perErnst[ernst] = tel("ernst", ernst);
  if (bekend && punten.some((punt) => punt.ernst === ONBEKEND)) perErnst[ONBEKEND] = tel("ernst", ONBEKEND);

  const perHoofdstuk = {};
  const hoofdstukken = [...new Set([...eisen.map((eis) => eis.hoofdstuk), ...(bekend ? punten.map((punt) => punt.hoofdstuk) : [])])];
  for (const hoofdstuk of hoofdstukken.sort(hoofdstukVolgorde)) perHoofdstuk[hoofdstuk] = tel("hoofdstuk", hoofdstuk);
  return { perErnst, perHoofdstuk };
}

/**
 * Rendert de pagina en het aantallenbestand uit het databestand, zonder netwerk- of bestandstoegang.
 * `issueStatus` is per issuenummer "OPEN" of "CLOSED". `bord` is `{ gelezen: false }` of
 * `{ gelezen: true, draftItems: [{ ernst, hoofdstuk }] }`. Een open punt is een eis met een nog open
 * issue of een open draft-item van het bord; op de pagina staat het alleen als aantal.
 */
export function renderRapport(data, issueStatus = {}, bord = { gelezen: false }) {
  valideer(data);
  const draftItems = valideerBord(bord);
  const { stand } = data;
  const eisen = data.eisen
    .map((eis) => ({ ...eis, status: effectieveStatus(eis, issueStatus) }))
    .sort((a, b) => hoofdstukVolgorde(a.hoofdstuk, b.hoofdstuk) || a.id.localeCompare(b.id, "en", { numeric: true }));

  const opgelost = eisen.filter((eis) => eis.status === "voldoet" && isGesloten(eis, issueStatus));
  const punten = eisen
    .filter((eis) => eis.issue !== undefined && !isGesloten(eis, issueStatus))
    .map((eis) => ({ ernst: eis.ernst, hoofdstuk: eis.hoofdstuk }))
    .concat(draftItems);
  const { perErnst, perHoofdstuk } = telOpenPunten(punten, eisen, bord.gelezen);
  const aantallen = {
    datum: stand.datum,
    commit: stand.commit,
    bordGelezen: bord.gelezen,
    perErnst,
    perHoofdstuk,
    teHerbeoordelen: eisen.filter((eis) => eis.status === "te-herbeoordelen").length,
  };

  const regels = [
    "# OWASP ASVS 5.0",
    "",
    "Verificatierapport: gedeelde runtime met BFF",
    "",
    "Gegenereerd uit docs/asvs-bff.json via mise run compliance:asvs-bijwerken; wijzig het databestand, niet deze pagina.",
    "",
    `**Stand:** tag \`${stand.tag}\`, commit \`${stand.commit}\`, getoetst op ${stand.datum}.`,
    "",
    "## Samenvatting",
    "",
    "| Status | Aantal eisen |",
    "|---|---|",
    ...STATUSSEN.map((status) => `| ${STATUSLABEL[status]} | ${eisen.filter((eis) => eis.status === status).length} |`),
    `| **Totaal** | **${eisen.length}** |`,
    "",
    '"Niet geverifieerd" is geen "voldoet": het bewijs ontbreekt of lag buiten de toets. Onbekend is niet nul.',
    "",
    "Een eis met een gesloten issue wordt nooit automatisch \"voldoet\": zij staat te herbeoordelen tot iemand haar opnieuw " +
      "toetst en het databestand bijwerkt. Een eis die te herbeoordelen is, telt niet als open punt en niet als opgelost.",
    "",
    `Opgeloste punten (het issue is gesloten en de eis voldoet bij de laatste toets): ${opgelost.length}.`,
    "",
    "## Open punten",
    "",
    "Een open punt is een eis met een nog open issue, of een open draft-item op het privébord. Open punten staan hier alleen " +
      "als aantal, per ernst en per hoofdstuk. Wat de punten zijn, staat in de issues en op het bord, niet op deze pagina.",
    "",
  ];

  if (bord.gelezen) {
    regels.push("| Ernst | Aantal open punten |", "|---|---|");
    for (const [ernst, aantal] of Object.entries(perErnst)) regels.push(`| ${ERNSTLABEL[ernst]} | ${aantal} |`);
    regels.push(`| **Totaal** | **${punten.length}** |`, "", "| Hoofdstuk | Aantal open punten |", "|---|---|");
    for (const [hoofdstuk, aantal] of Object.entries(perHoofdstuk)) {
      regels.push(`| ${hoofdstuk === ONBEKEND ? ERNSTLABEL[ONBEKEND] : hoofdstuk} | ${aantal} |`);
    }
  } else {
    regels.push(
      "Het privébord is niet meegenomen bij deze generatie (het bord is niet gelezen). De aantallen open punten zijn daardoor " +
        "onbekend, niet nul.",
      "",
      "| Ernst | Aantal open punten |",
      "|---|---|",
      ...ERNSTEN.map((ernst) => `| ${ERNSTLABEL[ernst]} | onbekend |`),
      "",
      "| Hoofdstuk | Aantal open punten |",
      "|---|---|",
      ...Object.keys(perHoofdstuk).map((hoofdstuk) => `| ${hoofdstuk} | onbekend |`),
    );
  }

  regels.push(
    "",
    "## Toetsing per eis",
    "",
    "Per eis staan het niveau en de status. Van een eis die voldoet of niet van toepassing is, staat het bewijs of de " +
      "vastgelegde afwijking erbij. Van een eis die niet voldoet, gedeeltelijk voldoet, niet is geverifieerd of nog moet " +
      "worden herbeoordeeld, staat alleen de status: de bevinding zelf staat niet op deze pagina.",
    "",
    "| Eis | Niveau | Status | Bewijs | Afwijking |",
    "|---|---|---|---|---|",
  );
  for (const eis of eisen) {
    // Bewijs en afwijking horen bij een eis die voldoet of niet van toepassing is; bij een bevinding tonen ze niets.
    const toonUitleg = eis.status === "voldoet" || eis.status === "niet-van-toepassing";
    regels.push(
      `| ${cel(eis.id)} | L${eis.niveau} | ${STATUSLABEL[eis.status]} | ${toonUitleg ? leegOf(eis.bewijs) : "-"} | ${toonUitleg ? leegOf(eis.afwijking) : "-"} |`,
    );
  }

  regels.push(
    "",
    "## Opgeloste punten",
    "",
    "Deze eisen hadden een bevinding met een issue. Het issue is gesloten en bij de laatste toets voldoet de eis.",
    "",
    "| Eis | Toetsdatum | Issue |",
    "|---|---|---|",
  );
  if (opgelost.length === 0) regels.push("| geen | - | - |");
  for (const eis of opgelost) regels.push(`| ${cel(eis.id)} | ${eis.toetsdatum} | ${issueLink(eis.issue)} |`);

  return { pagina: `${regels.join("\n")}\n`, aantallen };
}

// --- De CLI: gh en bestanden ---

/** De ene plek waar gh wordt aangeroepen; de test geeft een nep-gh mee in plaats van deze. */
export function gh(args) {
  return execFileSync("gh", args, { encoding: "utf8", maxBuffer: MAX_BUFFER });
}

/** Het issue-nummer van een bord-item: uit `content.number`, anders uit `content.url`; een draft-item heeft geen van beide. */
function itemNummer(item) {
  if (typeof item.content?.number === "number") return item.content.number;
  return Number(/\/(?:issues|pull)\/(\d+)/.exec(item.content?.url ?? "")?.[1]) || null;
}

/** De ernst zoals het databestand en het rapport haar schrijven; een andere waarde telt als onbekend. */
function ernstUitBord(waarde) {
  const ernst = typeof waarde === "string" ? waarde.trim().toLowerCase() : "";
  return ERNSTEN.includes(ernst) ? ernst : ONBEKEND;
}

/** Het hoofdstuk in de vorm V10; een andere waarde telt als onbekend. */
function hoofdstukUitBord(waarde) {
  const deel = typeof waarde === "string" ? waarde.trim().match(/^(?:V)?(\d+)$/i) : null;
  return deel === null ? ONBEKEND : `V${deel[1]}`;
}

/**
 * Leest het databestand, haalt per issue de status op en (alleen met `bord`) de draft-items van het
 * privébord, en rendert de pagina en het aantallenbestand. Standaard een dry-run die meldt wat er zou
 * veranderen; met `schrijf` schrijft het de bestanden die anders zijn.
 */
export function asvsRapportBijwerken({
  root = ROOT,
  gh: ghAanroep = gh,
  lees = leesBestand,
  schrijver = schrijfBestand,
  schrijf = false,
  bord = null,
  log = console.log,
}) {
  const databestand = lees(join(root, DATABESTAND));
  if (databestand === null) throw new Error(`${DATABESTAND} ontbreekt.`);
  let data;
  try {
    data = JSON.parse(databestand);
  } catch (fout) {
    throw new Error(`${DATABESTAND} is geen geldige JSON: ${fout.message}`);
  }
  valideer(data);

  // Per issue de status, één aanroep per nummer.
  const issueStatus = {};
  for (const nummer of new Set(data.eisen.flatMap((eis) => (eis.issue === undefined ? [] : [eis.issue])))) {
    let state;
    try {
      state = JSON.parse(ghAanroep(["issue", "view", String(nummer), "--json", "state"]))?.state;
    } catch (fout) {
      throw new Error(`issue ${nummer}: de status ophalen via gh is mislukt: ${fout.message}`);
    }
    if (state !== "OPEN" && state !== "CLOSED") throw new Error(`issue ${nummer}: onbekende status "${state}"`);
    issueStatus[nummer] = state;
  }

  // Het bord: alleen draft-items tellen, als ernst en hoofdstuk. Een item met een issue telt hier niet;
  // dat punt telt via het databestand, of het is geen eis uit het rapport.
  let bordInvoer = { gelezen: false };
  if (bord !== null) {
    const uitvoer = ghAanroep(["project", "item-list", String(bord), "--owner", EIGENAAR, "--format", "json", "--limit", String(LIMIET)]);
    let antwoord;
    try {
      antwoord = JSON.parse(uitvoer);
    } catch {
      // Geen deel van de uitvoer of van de oorspronkelijke fout: het privébord kan er inhoud in hebben.
      throw new Error("Uitvoer van gh project item-list is geen geldige JSON");
    }
    const items = antwoord?.items ?? [];
    if (typeof antwoord?.totalCount === "number" && antwoord.totalCount > items.length) {
      throw new Error(
        `Project ${bord} heeft ${antwoord.totalCount} items maar er zijn er ${items.length} opgehaald; ` +
          "verhoog de limiet in scripts/asvs-rapport.mjs bewust.",
      );
    }
    const draftItems = [];
    let metIssue = 0;
    let onbekend = 0;
    for (const item of items) {
      if (itemNummer(item) !== null) {
        metIssue++;
        continue;
      }
      const draftItem = { ernst: ernstUitBord(item[VELDEN.Ernst]), hoofdstuk: hoofdstukUitBord(item[VELDEN.Hoofdstuk]) };
      if (draftItem.ernst === ONBEKEND || draftItem.hoofdstuk === ONBEKEND) onbekend++;
      draftItems.push(draftItem);
    }
    bordInvoer = { gelezen: true, draftItems };
    log(
      `Bord ${bord}: ${draftItems.length} draft-item(s) geteld; ${metIssue} item(s) met een issue niet ` +
        "(die tellen alleen mee via het databestand).",
    );
    if (onbekend > 0) {
      log(
        `  ${onbekend} draft-item(s) met een onbekende Ernst of Hoofdstuk; die tellen als onbekend. ` +
          "Controleer de veldnamen en opties van het bord tegen VELDEN in scripts/asvs-rapport.mjs.",
      );
    }
  }

  const { pagina, aantallen } = renderRapport(data, issueStatus, bordInvoer);
  const doelen = [
    [PAGINA, pagina],
    [AANTALLENBESTAND, `${JSON.stringify(aantallen, null, 2)}\n`],
  ];
  const teSchrijven = [];
  for (const [pad, inhoud] of doelen) {
    const huidig = lees(join(root, pad));
    if (huidig === null) {
      log(`${pad}: nieuw`);
      teSchrijven.push([pad, inhoud]);
    } else if (normaliseer(huidig) === inhoud) {
      log(`${pad}: ongewijzigd`);
    } else {
      log(`${pad}: zou wijzigen (eerste verschil op regel ${eersteVerschil(normaliseer(huidig), inhoud)})`);
      teSchrijven.push([pad, inhoud]);
    }
  }
  const aantallenGewijzigd = teSchrijven.some(([pad]) => pad === AANTALLENBESTAND);

  if (!schrijf) {
    if (aantallenGewijzigd) {
      log(`\n${AANTALLENBESTAND} zou worden:\n${JSON.stringify(aantallen, null, 2)}\n`);
    }
    log(
      `\nDry-run: ${teSchrijven.length} bestand(en) zouden wijzigen, niets geschreven. ` +
        "Voeg -- --schrijf toe om de pagina en het aantallenbestand te schrijven." +
        (bord === null ? " Het bord is niet meegenomen: voeg --bord <nummer> toe om het wel te lezen." : ""),
    );
    return;
  }
  for (const [pad, inhoud] of teSchrijven) schrijver(join(root, pad), inhoud);
  log(`\n${teSchrijven.length} bestand(en) geschreven${bord === null ? "; het bord is niet meegenomen" : ""}.`);
}

/** Het regelnummer (1-gebaseerd) van het eerste verschil tussen twee teksten. */
function eersteVerschil(was, wordt) {
  const oud = was.split("\n");
  const nieuw = wordt.split("\n");
  const index = nieuw.findIndex((regel, i) => regel !== oud[i]);
  return index === -1 ? nieuw.length : index + 1;
}

/** Bestanden vergelijken op inhoud, niet op regeleinden: een checkout met CRLF is geen wijziging. */
function normaliseer(tekst) {
  return tekst.replace(/\r\n/g, "\n");
}

const ROOT = resolve(fileURLToPath(import.meta.url), "../..");
const leesBestand = (pad) => (existsSync(pad) ? readFileSync(pad, "utf8") : null);
const schrijfBestand = (pad, inhoud) => writeFileSync(pad, inhoud);

if (process.argv[1]?.endsWith("asvs-rapport.mjs")) {
  const argv = process.argv.slice(2).filter((arg) => arg !== "--");
  const bordIndex = argv.indexOf("--bord");
  try {
    const bord = bordIndex === -1 ? null : Number(argv[bordIndex + 1]);
    const over = argv.filter((arg, i) => arg !== "--schrijf" && i !== bordIndex && i !== bordIndex + 1);
    if (over.length > 0) throw new Error(`onbekend argument: ${over.join(", ")} (gebruik --schrijf of --bord <nummer>)`);
    if (bord !== null && !Number.isInteger(bord)) throw new Error("--bord verwacht het nummer van het project");
    asvsRapportBijwerken({ schrijf: argv.includes("--schrijf"), bord });
  } catch (fout) {
    console.error(`compliance:asvs-bijwerken: ${fout.message}`);
    process.exitCode = 1;
  }
}
