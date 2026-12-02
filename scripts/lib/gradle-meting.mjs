// Parseerlogica voor `mise run backend:meting`: zet het Gradle-profiel (--profile, HTML) en de JUnit-XML
// van de testtaken om in duur per Gradle-taak en per testklasse. Geen bestandstoegang hier.

// Gradle schrijft duren als "5.939s", "2m 3.5s" of "1h 1m 1s".
export function parseDuur(tekst) {
  const m = /^\s*(?:(\d+)h)?\s*(?:(\d+)m)?\s*(?:([\d.]+)s)?\s*$/.exec(tekst);
  if (!m || (m[1] === undefined && m[2] === undefined && m[3] === undefined)) return null;
  return Number(m[1] ?? 0) * 3600 + Number(m[2] ?? 0) * 60 + Number(m[3] ?? 0);
}

// Let op: het HTML-formaat van het profielrapport (tabblad id="tab4") hangt af van de Gradle-versie;
// bij een niet-herkend formaat geeft dit een lege lijst en waarschuwt het aanroepende script.
// Alleen het tabblad "Task Execution"; de rijen met resultaat "(total)" zijn project-totalen, geen taken.
export function parseProfileTaken(html) {
  const start = html.indexOf('id="tab4"');
  if (start < 0) return [];
  const eind = html.indexOf('class="tab"', start + 1);
  const blok = html.slice(start, eind < 0 ? undefined : eind);
  const taken = [];
  const rij = /<tr>\s*<td[^>]*>([^<]*)<\/td>\s*<td[^>]*>([^<]*)<\/td>\s*<td[^>]*>([^<]*)<\/td>\s*<\/tr>/g;
  for (const [, taak, duur, resultaat] of blok.matchAll(rij)) {
    const seconden = parseDuur(duur);
    if (seconden === null || resultaat.trim() === "(total)") continue;
    taken.push({ taak: taak.trim(), seconden, resultaat: resultaat.trim() });
  }
  return taken;
}

export function parseJunitXml(xml, bron) {
  const m = /<testsuite\b([^>]*)>/.exec(xml);
  if (!m) return null;
  const attr = (naam) => new RegExp(`(?:^|\\s)${naam}="([^"]*)"`).exec(m[1])?.[1];
  const klasse = attr("name");
  const seconden = Number(attr("time"));
  if (!klasse || Number.isNaN(seconden)) return null;
  return { klasse, bron, tests: Number(attr("tests") ?? 0), seconden };
}

export const perKlasse = (klassen) => [...klassen].sort((a, b) => b.seconden - a.seconden);
export const perTaak = (taken) => taken.filter((t) => t.seconden > 0).sort((a, b) => b.seconden - a.seconden);

const som = (rijen) => rijen.reduce((n, r) => n + r.seconden, 0);

export function renderMarkdown({ taken, klassen, top = 20 }) {
  const t = perTaak(taken);
  const k = perKlasse(klassen);
  const regels = [
    `### Duur per Gradle-taak (top ${Math.min(top, t.length)} van ${t.length}, in seconden)`,
    "",
    "| Taak | Seconden |",
    "|---|---|",
    ...t.slice(0, top).map((r) => `| \`${r.taak}\` | ${r.seconden.toFixed(1)} |`),
    "",
    `Som taken: ${som(t).toFixed(1)} s (taken lopen deels parallel; dit is geen wall-time).`,
    "",
    `### Duur per testklasse (top ${Math.min(top, k.length)} van ${k.length}, in seconden)`,
    "",
    "| Klasse | Taak | Tests | Seconden |",
    "|---|---|---|---|",
    ...k.slice(0, top).map((r) => `| \`${r.klasse}\` | ${r.bron} | ${r.tests} | ${r.seconden.toFixed(2)} |`),
    "",
    `Som testklassen: ${som(k).toFixed(1)} s.`,
    "",
  ];
  return regels.join("\n");
}

export function renderCsv(klassen) {
  return ["klasse,bron,tests,seconden", ...perKlasse(klassen).map((r) => `${r.klasse},${r.bron},${r.tests},${r.seconden.toFixed(3)}`)].join("\n") + "\n";
}
