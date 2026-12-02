// Parseerlogica voor `mise run ci:waarom <pr>`: zet ruwe CI-uitvoer (gh-logs, pitest mutations.xml,
// SonarCloud-regels) om in korte, gestructureerde bevindingen. Geen netwerk of bestandstoegang hier.

const PREFIX = /^[^\t\n]*\t[^\t\n]*\t\d{4}-\d{2}-\d{2}T[\d:.]+Z ?/;

export function stripLogPrefix(line) {
  return line.replace(PREFIX, "");
}

function logLines(log) {
  return log.split(/\r?\n/).map(stripLogPrefix);
}

// ANSI-kleurcodes uit de logs halen, zowel als echt ESC-teken als in de letterlijke "^[[31m"-weergave van gh.
const ANSI = new RegExp(`(?:${String.fromCharCode(27)}|\\^\\[)\\[[0-9;]*m`, "g");
// Echo's van het script zelf (bijvoorbeeld `echo "::error::..."`) zijn geen uitvoer van de fout.
const ECHO = /^(\[command\]|echo\b)/;
const GENERIC_EXIT = /^Process completed with exit code \d+\.?$/;

// De eerste echte fout; de generieke "exit code"-regel van GitHub Actions telt pas als niets beters is gevonden.
export function firstError(log) {
  const lines = logLines(log)
    .map((l) => l.replace(ANSI, "").trim())
    .filter((l) => !ECHO.test(l))
    .map((l) => l.replace(/^.*?::error::/, "##[error]"));
  const wrong = lines.findIndex((l) => l.trim() === "* What went wrong:");
  if (wrong >= 0 && lines[wrong + 1]?.trim()) return lines[wrong + 1].trim();
  const annotated = lines.filter((l) => l.startsWith("##[error]")).map((l) => l.slice("##[error]".length).trim());
  const specific = annotated.find((l) => !GENERIC_EXIT.test(l));
  if (specific) return specific;
  const isNoise = (l) => l.startsWith("##") || /\bWARN(ING)?\b/.test(l);
  const generic =
    lines.find((l) => !isNoise(l) && /\bERROR\b/.test(l)) ?? lines.find((l) => !isNoise(l) && /\berror\b/i.test(l));
  if (generic) return generic.trim();
  return annotated[0] ?? null;
}

const GRADLE_FAILED = /^(\S.* > .*?) FAILED$/;
const VITEST_FAILED = /^\s*FAIL\s+(\S.*)$/;

export function failingTests(log) {
  const lines = logLines(log);
  const result = [];
  for (let i = 0; i < lines.length; i++) {
    const gradle = GRADLE_FAILED.exec(lines[i]);
    const vitest = gradle ? null : VITEST_FAILED.exec(lines[i]);
    const name = (gradle ?? vitest)?.[1].trim();
    if (!name) continue;
    // Het blok loopt tot de volgende testregel of lege regel; zoek daarin de oorzaak.
    const block = [];
    for (let j = i + 1; j < lines.length; j++) {
      if (/ (PASSED|FAILED|SKIPPED)$/.test(lines[j]) || VITEST_FAILED.test(lines[j]) || lines[j].startsWith("* ")) break;
      if (lines[j].trim()) block.push(lines[j].trim());
    }
    const caused = block.find((l) => l.startsWith("Caused by:"));
    const cause = caused ? caused.slice("Caused by:".length).trim() : block[0];
    result.push({ name, cause: cause ?? null });
  }
  return result;
}

const ENTITIES = { "&lt;": "<", "&gt;": ">", "&quot;": '"', "&apos;": "'", "&amp;": "&" };
const decode = (s) => s.replace(/&(lt|gt|quot|apos|amp);/g, (m) => ENTITIES[m]);

function tag(block, name) {
  const m = new RegExp(`<${name}>([\\s\\S]*?)</${name}>`).exec(block);
  return m ? decode(m[1]) : "";
}

// Per klasse met minstens een overlevende of ongedekte mutant: score en de mutanten met regelnummer.
export function pitestSurvivors(xml) {
  const perClass = new Map();
  for (const m of xml.matchAll(/<mutation\b[^>]*status='([A-Z_]+)'[^>]*>([\s\S]*?)<\/mutation>/g)) {
    const [, status, body] = m;
    const klasse = tag(body, "mutatedClass");
    const entry = perClass.get(klasse) ?? { klasse, gedood: 0, totaal: 0, overlevers: [] };
    entry.totaal++;
    if (status === "KILLED" || status === "TIMED_OUT" || status === "MEMORY_ERROR") entry.gedood++;
    if (status === "SURVIVED" || status === "NO_COVERAGE") {
      entry.overlevers.push({
        regel: Number(tag(body, "lineNumber")),
        status,
        beschrijving: tag(body, "description"),
      });
    }
    perClass.set(klasse, entry);
  }
  return [...perClass.values()]
    .filter((e) => e.overlevers.length > 0)
    .map((e) => ({
      klasse: e.klasse,
      score: Math.floor((100 * e.gedood) / e.totaal),
      gedood: e.gedood,
      totaal: e.totaal,
      overlevers: e.overlevers.sort((a, b) => a.regel - b.regel),
    }));
}

export function collapseRanges(numbers) {
  const sorted = [...numbers].sort((a, b) => a - b);
  const parts = [];
  for (let i = 0; i < sorted.length; ) {
    let j = i;
    while (j + 1 < sorted.length && sorted[j + 1] === sorted[j] + 1) j++;
    parts.push(j > i ? `${sorted[i]}-${sorted[j]}` : `${sorted[i]}`);
    i = j + 1;
  }
  return parts.join(", ");
}

// Regels uit de SonarCloud-API `sources/lines`: nieuw in de PR en uitgevoerd door nul tests.
export function uncoveredNewLines(lines) {
  return lines.filter((l) => l.isNew && l.lineHits === 0).map((l) => l.line);
}

export function parseRunId(url) {
  return /\/actions\/runs\/(\d+)/.exec(url ?? "")?.[1] ?? null;
}
