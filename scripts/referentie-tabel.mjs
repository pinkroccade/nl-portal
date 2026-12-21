#!/usr/bin/env node
// Referentietabel van het tenantbestand (#1362, ADR 0038): de tabel in site/hosting-en-configuratie/tenantbestand-referentie.md
// wordt gegenereerd uit backend/schema/referentie.json, dat zelf uit de KDoc van de configuratieklassen komt
// (`mise run backend:referentie`). Wijzig de KDoc en de code, niet de tabel. De standaardwaarde komt uit een runtime-instantie van de
// configuratieklasse (ADR 0038, besluit 2, #1369); waar ze niet betrouwbaar af te leiden is staat er "ja, zie omschrijving".
// `node scripts/referentie-tabel.mjs` schrijft (mise run docs:referentie); `--check` faalt bij een afwijkende tabel
// (mise run docs:referentie-check, onderdeel van mise run lint).
import { readFileSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
export const BRON = "backend/schema/referentie.json";
export const DOC = "site/hosting-en-configuratie/tenantbestand-referentie.md";
export const START = "<!-- referentie:start (gegenereerd door scripts/referentie-tabel.mjs uit referentie.json; wijzig de KDoc, niet dit blok) -->";
export const EINDE = "<!-- referentie:einde -->";

/**
 * Maakt tekst veilig voor een tabelcel: KDoc-verwijzingen (`[NAAM]`) worden code, en buiten code-spans worden backslash, pipe,
 * `*` en `_` (Markdown-opmaak), HTML en Vue-interpolatie onschadelijk gemaakt. Code tussen backticks blijft staan, alleen met
 * een escaped pipe en zonder interpolatie.
 */
export function cel(tekst) {
  if (tekst == null || tekst === "") return "";
  return String(tekst)
    .replace(/\r?\n/g, " ")
    .replace(/\[([A-Za-z_][\w.]*)\](?!\()/g, "`$1`")
    .split(/(`[^`]*`)/)
    .map((deel, i) =>
      i % 2 === 1
        ? deel.replace(/\|/g, "\\|").replace(/\{\{/g, "{ {")
        : deel
            .replace(/\\/g, "\\\\")
            .replace(/[|*_]/g, "\\$&")
            .replace(/</g, "&lt;")
            .replace(/>/g, "&gt;")
            .replace(/\{\{/g, "{ {"),
    )
    .join("");
}

const anker = (naam) => `enum-${naam.toLowerCase()}`;

/** Het type in woorden; een enum verwijst naar zijn waardentabel. */
export function typeTekst(type) {
  if (typeof type === "string") return type;
  switch (type.soort) {
    case "lijst":
      return `lijst van ${typeTekst(type.element)}`;
    case "map":
      return `map van ${typeTekst(type.sleutel)} naar ${typeTekst(type.waarde)}`;
    case "enum":
      return `[${type.enum}](#${anker(type.enum)})`;
    default:
      return type.soort;
  }
}

const jaNee = (b) => (b ? "ja" : "nee");

/**
 * De standaardwaarde zoals ze in het tenantbestand staat (JSON in code). Een veld met een standaard waarvan de waarde niet
 * betrouwbaar af te leiden is (een nest of afhankelijk van een ander veld) verwijst naar de omschrijving; een standaard die `null`
 * is, is "niet ingesteld" (de omschrijving zegt of er dan een terugvalwaarde geldt); een veld zonder standaard krijgt een streepje.
 */
export function standaardTekst(veld) {
  if (!veld.heeftStandaard) return "—";
  if (!("standaard" in veld)) return "ja, zie omschrijving";
  if (veld.standaard === null) return "niet ingesteld";
  // Een backtick in de waarde zou de code-span afsluiten; JSON kent daar de ontsnapping \u0060 voor.
  const json = JSON.stringify(veld.standaard).replace(/`/g, "\\u0060").replace(/\|/g, "\\|").replace(/\{\{/g, "{ {");
  return `\`${json}\``;
}

/** Vaste volgorde, ook als referentie.json ooit anders gesorteerd is: op pad, zonder taalafhankelijke vergelijking. */
const opPad = (a, b) => (a.pad < b.pad ? -1 : a.pad > b.pad ? 1 : 0);

export function renderVelden(velden) {
  const rijen = [...velden].sort(opPad).map(
    (v) =>
      `| \`${v.pad}\` | ${typeTekst(v.type)} | ${jaNee(v.verplicht)} | ${standaardTekst(v)} | ${jaNee(v.nietErfbaar)} | ${cel(v.omschrijving)} |`,
  );
  return ["| Pad | Type | Verplicht | Standaard | Niet erfbaar | Omschrijving |", "|---|---|---|---|---|---|", ...rijen].join("\n");
}

/** Per enum een kop met de waarden: de spelling zoals in het tenantbestand, en de naam in de code. Zonder spelling staat er een streepje. */
export function renderEnums(enums) {
  return [...enums]
    .sort((a, b) => (a.naam < b.naam ? -1 : a.naam > b.naam ? 1 : 0))
    .map((e) => {
      const rijen = e.waarden.map((w) => `| ${w.spelling ? `\`${w.spelling}\`` : "—"} | \`${w.naam}\` | ${cel(w.omschrijving)} |`);
      return [`#### ${e.naam} {#${anker(e.naam)}}`, "", "| In het tenantbestand | Naam in de code | Omschrijving |", "|---|---|---|", ...rijen].join("\n");
    })
    .join("\n\n");
}

export function renderBlok(referentie) {
  return [
    "### Velden",
    "",
    renderVelden(referentie.velden),
    "",
    "### Enumwaarden",
    "",
    "Een streepje bij *In het tenantbestand* betekent dat deze waarde geen eigen spelling heeft in het tenantbestand.",
    "",
    renderEnums(referentie.enums),
  ].join("\n");
}

function grenzen(md) {
  const a = md.indexOf(START);
  const b = md.indexOf(EINDE);
  if (a < 0 || b < a) throw new Error(`${DOC}: de markeringen ${START} en ${EINDE} ontbreken`);
  return [a + START.length, b];
}

export function vervangBlok(md, blok) {
  const [a, b] = grenzen(md);
  const eol = md.includes("\r\n") ? "\r\n" : "\n";
  return `${md.slice(0, a)}${eol}${blok.replace(/\r?\n/g, eol)}${eol}${md.slice(b)}`;
}

/** null als de tabel in het document klopt, anders een melding. */
export function controleer(md, referentie) {
  return vervangBlok(md, renderBlok(referentie)) === md
    ? null
    : `${DOC} is niet actueel met ${BRON}. Draai 'mise run docs:referentie' en commit het resultaat.`;
}

function main() {
  const referentie = JSON.parse(readFileSync(resolve(ROOT, BRON), "utf8"));
  const pad = resolve(ROOT, DOC);
  const md = readFileSync(pad, "utf8");
  if (process.argv.includes("--check")) {
    const melding = controleer(md, referentie);
    if (melding) {
      console.error(melding);
      process.exit(1);
    }
    console.log(`${DOC} is actueel.`);
    return;
  }
  const nieuw = vervangBlok(md, renderBlok(referentie));
  if (nieuw !== md) writeFileSync(pad, nieuw);
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) main();
