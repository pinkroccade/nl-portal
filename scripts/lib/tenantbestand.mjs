// Het toegestane subset en de pariteit met de Kotlin-lezer staan in site/hosting-en-configuratie/tenantbestand-flag-en-secret-store.md (#het-toegestane-yaml-subset); tenantbestand-pariteit.test.mjs dwingt ze af.
// Leest de tenantbestanden (`base.yaml` + `<oin>.yaml`, zie backend/schema/tenant.schema.json) voor de dev-scripts.
// Het repo heeft geen root-`package.json` en dus geen YAML-dependency; dit is een parser voor precies de vorm van het
// tenantbestand: `sleutel: waarde`, geneste mappen, lijsten (blok en `[a, b]`), commentaar en gequote tekst. Alles daarbuiten
// geeft een fout. De echte validatie (schema en regels) blijft die van de tenantvalidator in `backend/core`; deze lezer
// controleert alleen wat het genereren nodig heeft. Samenvoegen als in `TenantFileLoader`: mappen diep, lijsten vervangen.
// Zusterbestand: capabilities-yaml.mjs leest een andere deelverzameling met dezelfde reden; ze delen bewust geen code (andere vormen).
// `voegTenantSamen` (lijsten vervangen, als `TenantFileLoader`) en `voegSamen` in realm.mjs (lijsten achter elkaar) hebben bewust tegengestelde lijstregels.

import { readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";

// Gewone tekst die YAML 1.1 (SnakeYAML, de Kotlin-lezer) als iets anders leest dan tekst. Staat zoiets zonder aanhalingstekens in
// het tenantbestand, dan weigert deze lezer het in plaats van te raden; zet de waarde tussen aanhalingstekens.
const BOOLEAN_11 = /^(yes|no|on|off|true|false)$/i;
const NULL_11 = /^(~|null)$/i;
const GETAL_11 = /^[-+]?(\d[\d_]*|\.\d[\d_]*)(\.[\d_]*)?([eE][-+]?\d+)?$|^[-+]?0[xXbB][0-9a-fA-F_]+$|^[-+]?\d[\d_]*(:[0-5]?\d)+(\.\d*)?$|^[-+]?\.(inf|nan)$/i;
const DATUM_11 = /^\d{4}-\d\d?-\d\d?([Tt ].*)?$/;

/** Een gewone (niet-gequote) waarde: true, false, een gewoon geheel getal, of tekst. */
function gewoneWaarde(s, regel) {
  if (s === "true") return true;
  if (s === "false") return false;
  if (/^(0|-?[1-9]\d*)$/.test(s) && Number.isSafeInteger(Number(s))) return Number(s);
  if (BOOLEAN_11.test(s) || NULL_11.test(s) || GETAL_11.test(s) || DATUM_11.test(s)) {
    throw new Error(`Regel ${regel}: een gewone waarde die YAML als boolean, null, getal of datum leest; zet haar tussen aanhalingstekens`);
  }
  if (/^[@`%]/.test(s) || s.includes(": ") || s.endsWith(":")) throw new Error(`Regel ${regel}: gewone tekst begint niet met @, een backtick of % en bevat geen dubbele punt; zet haar tussen aanhalingstekens`);
  return s;
}

/** Een gequote tekst, zonder escapes: `''` in enkele aanhalingstekens, geen backslash in dubbele. Na het sluitteken volgt niets. */
function gequoteWaarde(s, regel) {
  const q = s[0];
  let tekst = "";
  for (let i = 1; i < s.length; i++) {
    const c = s[i];
    if (q === '"' && c === "\\") throw new Error(`Regel ${regel}: een backslash in dubbele aanhalingstekens wordt niet ondersteund; gebruik enkele aanhalingstekens`);
    if (c === q) {
      if (q === "'" && s[i + 1] === "'") {
        tekst += "'";
        i++;
        continue;
      }
      if (i !== s.length - 1) throw new Error(`Regel ${regel}: tekst na het sluitende aanhalingsteken`);
      return tekst;
    }
    tekst += c;
  }
  throw new Error(`Regel ${regel}: tekst niet afgesloten`);
}

/** Splitst de binnenkant van een `[a, b]`-lijst op komma's buiten aanhalingstekens. */
function lijstDelen(binnen) {
  const delen = [];
  let quote = null;
  let begin = 0;
  for (let i = 0; i < binnen.length; i++) {
    const c = binnen[i];
    if (quote) {
      if (c === quote) quote = null;
    } else if (c === '"' || c === "'") quote = c;
    else if (c === ",") {
      delen.push(binnen.slice(begin, i));
      begin = i + 1;
    }
  }
  delen.push(binnen.slice(begin));
  return delen;
}

function waarde(ruw, regel) {
  const s = ruw.trim();
  if (s.startsWith("&") || s.startsWith("*")) throw new Error(`Regel ${regel}: alias of anker in YAML wordt niet ondersteund`);
  if (s === "{}") return {};
  if (s.startsWith("{") || s.startsWith("|") || s.startsWith(">") || s.startsWith("!")) throw new Error(`Regel ${regel}: YAML-vorm buiten het tenantbestand`);
  if (s.startsWith("[")) {
    if (!s.endsWith("]")) throw new Error(`Regel ${regel}: lijst niet afgesloten`);
    const binnen = s.slice(1, -1).trim();
    return binnen === "" ? [] : lijstDelen(binnen).map((deel) => waarde(deel, regel));
  }
  if (s.startsWith('"') || s.startsWith("'")) return gequoteWaarde(s, regel);
  return gewoneWaarde(s, regel);
}

/** Haalt een commentaar aan het eind van de regel weg, buiten aanhalingstekens. */
function zonderCommentaar(regel) {
  let quote = null;
  for (let i = 0; i < regel.length; i++) {
    const c = regel[i];
    if (quote) {
      if (c === quote) quote = null;
    } else if (c === '"' || c === "'") quote = c;
    else if (c === "#" && (i === 0 || /\s/.test(regel[i - 1]))) return regel.slice(0, i);
  }
  return regel;
}

export function parseTenantYaml(tekst) {
  const regels = tekst
    .split(/\r?\n/)
    .map((ruw, i) => ({ ruw, nummer: i + 1 }))
    .filter(({ ruw }) => zonderCommentaar(ruw).trim() !== "")
    .map(({ ruw, nummer }) => {
      const zonder = zonderCommentaar(ruw).replace(/\s+$/, "");
      if (/^\s*\t/.test(zonder)) throw new Error(`Regel ${nummer}: tab als inspringing is niet toegestaan`);
      return { inspringing: zonder.length - zonder.trimStart().length, tekst: zonder.trim(), nummer };
    });
  let positie = 0;

  function blok(inspringing) {
    const eerste = regels[positie];
    return eerste.tekst.startsWith("- ") || eerste.tekst === "-" ? lijst(inspringing) : map(inspringing);
  }

  function lijst(inspringing) {
    const uit = [];
    while (positie < regels.length && regels[positie].inspringing === inspringing && regels[positie].tekst.startsWith("-")) {
      const { tekst, nummer } = regels[positie++];
      const rest = tekst.slice(1).trim();
      if (rest === "" || /^[^"'\s][^"']*:\s*(.*)$/.test(rest) && !rest.startsWith("[")) throw new Error(`Regel ${nummer}: lijsten van mappen horen niet in een tenantbestand`);
      uit.push(waarde(rest, nummer));
    }
    return uit;
  }

  function map(inspringing) {
    const uit = {};
    while (positie < regels.length && regels[positie].inspringing === inspringing) {
      const { tekst, nummer } = regels[positie++];
      const m = /^([A-Za-z0-9_.-]+):(?:\s+(.*))?$/.exec(tekst);
      if (!m) throw new Error(`Regel ${nummer}: verwacht 'sleutel: waarde'`);
      if (typeof gewoneWaarde(m[1], nummer) !== "string") throw new Error(`Regel ${nummer}: een sleutel is tekst, geen getal of boolean`);
      if (Object.hasOwn(uit, m[1])) throw new Error(`Regel ${nummer}: dubbele sleutel ${m[1]}`);
      if (m[2] === undefined || m[2] === "") {
        const volgende = regels[positie];
        uit[m[1]] = volgende && volgende.inspringing > inspringing ? blok(volgende.inspringing) : null;
      } else {
        uit[m[1]] = waarde(m[2], nummer);
      }
    }
    if (positie < regels.length && regels[positie].inspringing > inspringing) throw new Error(`Regel ${regels[positie].nummer}: onverwachte inspringing`);
    return uit;
  }

  if (regels.length === 0 || (regels.length === 1 && regels[0].tekst === "{}")) return {};
  if (regels[0].tekst.startsWith("-")) throw new Error(`Regel ${regels[0].nummer}: een tenantbestand is een map van sleutels en waarden, geen lijst`);
  const uit = blok(regels[0].inspringing);
  if (positie < regels.length) throw new Error(`Regel ${regels[positie].nummer}: onverwachte inhoud`);
  return uit;
}

const isMap = (x) => x !== null && typeof x === "object" && !Array.isArray(x);

/** Mappen diep samenvoegen, al het andere (ook lijsten) vervangt de basis. */
export function voegTenantSamen(basis, tenant) {
  const uit = { ...basis };
  for (const [sleutel, w] of Object.entries(tenant)) uit[sleutel] = isMap(w) && isMap(uit[sleutel]) ? voegTenantSamen(uit[sleutel], w) : w;
  return uit;
}

/** Leest alle tenants uit een map, elk samengevoegd met `base.yaml`. */
export function leesTenantbestanden(map) {
  if (!statSync(map).isDirectory()) throw new Error(`${map} is geen map`);
  const bestanden = readdirSync(map).filter((naam) => naam.endsWith(".yaml")).sort();
  const basis = bestanden.includes("base.yaml") ? parseTenantYaml(readFileSync(join(map, "base.yaml"), "utf8")) : {};
  const tenants = bestanden
    .filter((naam) => naam !== "base.yaml")
    .map((naam) => {
      const tenant = voegTenantSamen(basis, parseTenantYaml(readFileSync(join(map, naam), "utf8")));
      if (`${tenant.oin}.yaml` !== naam) throw new Error(`${naam}: de bestandsnaam moet het OIN zijn (${tenant.oin}.yaml)`);
      return tenant;
    });
  if (tenants.length === 0) throw new Error(`Geen tenantbestanden in ${map}`);
  return tenants;
}
