#!/usr/bin/env node
// Verklaart waarom de CI van een PR rood is, in een paar regels per falende check:
// de eerste fout, falende tests, pitest-overlevers en door Sonar gemelde ongedekte nieuwe regels.
// Gebruik: mise run ci:waarom <pr-nummer>
//
// Alle netwerk- en bestandstoegang zit hier; de parseerlogica staat in lib/ci-waarom.mjs.
// Vereist de gh-cli (ingelogd). Sonar leest de publieke API (SONAR_TOKEN optioneel).

import { execFileSync } from "node:child_process";
import { mkdtempSync, readFileSync, readdirSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import {
  collapseRanges,
  failingTests,
  firstError,
  parseRunId,
  pitestSurvivors,
  uncoveredNewLines,
} from "./lib/ci-waarom.mjs";
import { SONAR_ORG, SONAR_PROJECTS, sonarHeaders } from "./lib/sonar.mjs";

const MAX_REGELS = 15;

function gh(args) {
  try {
    return execFileSync("gh", args, { encoding: "utf8", maxBuffer: 256 * 1024 * 1024, stdio: ["ignore", "pipe", "pipe"] });
  } catch (error) {
    // `gh pr checks` en `gh run view --log-failed` geven een exitcode ongelijk aan 0 bij rood of lopend.
    if (error.stdout) return error.stdout;
    throw new Error(String(error.stderr ?? error.message).trim());
  }
}

function pitestRapport(runId) {
  const dir = mkdtempSync(join(tmpdir(), "ci-waarom-"));
  try {
    gh(["run", "download", runId, "-n", "pitest-report", "-D", dir]);
    const xml = readdirSync(dir, { recursive: true }).find((f) => String(f).endsWith("mutations.xml"));
    return xml ? readFileSync(join(dir, String(xml)), "utf8") : null;
  } catch {
    return null;
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}

function toonPitest(xml) {
  const klassen = pitestSurvivors(xml);
  if (klassen.length === 0) return console.log("  pitest: geen overlevende mutanten in het rapport");
  for (const k of klassen) {
    console.log(`  pitest ${k.klasse}: score ${k.score}% (${k.gedood}/${k.totaal} gedood)`);
    for (const o of k.overlevers.slice(0, MAX_REGELS)) {
      console.log(`    regel ${o.regel}  ${o.status}: ${o.beschrijving}`);
    }
    if (k.overlevers.length > MAX_REGELS) console.log(`    ... en ${k.overlevers.length - MAX_REGELS} meer`);
  }
}

async function sonarJson(pad, params) {
  const url = new URL(`https://sonarcloud.io/api/${pad}`);
  for (const [k, v] of Object.entries(params)) url.searchParams.set(k, v);
  const res = await fetch(url, { headers: sonarHeaders() });
  if (!res.ok) throw new Error(`SonarCloud ${res.status} voor ${pad}`);
  return res.json();
}

async function toonSonar(project, pr) {
  const tree = await sonarJson("measures/component_tree", {
    component: project,
    pullRequest: pr,
    metricKeys: "new_uncovered_lines",
    qualifiers: "FIL",
    ps: "500",
  });
  const bestanden = tree.components.filter((c) => Number(c.measures?.[0]?.value ?? 0) > 0);
  if (bestanden.length === 0) return console.log(`  sonar ${project}: geen ongedekte nieuwe regels gemeld`);
  console.log(`  sonar ${project}: ongedekte nieuwe regels`);
  for (const b of bestanden) {
    const bron = await sonarJson("sources/lines", { key: b.key, pullRequest: pr });
    const regels = uncoveredNewLines(bron.sources ?? []);
    console.log(`    ${b.path}: ${regels.length ? collapseRanges(regels) : `${b.measures[0].value} regels`}`);
  }
}

async function main() {
  const pr = process.argv[2];
  if (!/^\d+$/.test(pr ?? "")) {
    console.error("Gebruik: mise run ci:waarom <pr-nummer>");
    process.exit(2);
  }

  const checks = JSON.parse(gh(["pr", "checks", pr, "--json", "name,bucket,link,workflow"]));
  const lopend = checks.filter((c) => c.bucket === "pending");
  const falend = checks.filter((c) => c.bucket === "fail" || c.bucket === "cancel");
  if (lopend.length > 0) {
    console.log(`Run loopt nog, logs nog niet beschikbaar voor: ${lopend.map((c) => c.name).join(", ")}`);
  }
  if (falend.length === 0) {
    console.log(lopend.length > 0 ? "Tot nu toe geen falende checks." : `PR #${pr}: geen falende checks.`);
    return;
  }

  const sonarGedaan = new Set();
  const pitestGedaan = new Set();
  for (const check of falend) {
    console.log(`\n== ${check.name} (${check.bucket === "cancel" ? "geannuleerd" : "gefaald"})`);
    const sonar = /[?&]id=([^&]+)&pullRequest=/.exec(check.link ?? "");
    if (sonar) {
      const project = decodeURIComponent(sonar[1]);
      if (SONAR_PROJECTS.includes(project) && !sonarGedaan.has(project)) {
        sonarGedaan.add(project);
        await toonSonar(project, pr).catch((e) => console.log(`  sonar: kon niet lezen (${e.message})`));
      } else {
        console.log(`  zie ${check.link} (organisatie ${SONAR_ORG})`);
      }
      continue;
    }

    const runId = parseRunId(check.link);
    if (!runId) {
      console.log(`  geen GitHub Actions-run; zie ${check.link}`);
      continue;
    }
    const runStatus = JSON.parse(gh(["run", "view", runId, "--json", "status"])).status;
    if (runStatus !== "completed") {
      console.log("  run loopt nog, logs nog niet beschikbaar");
      continue;
    }
    const jobId = /\/job\/(\d+)/.exec(check.link)?.[1];
    let log = "";
    try {
      log = gh(["run", "view", runId, "--log-failed", ...(jobId ? ["--job", jobId] : [])]);
    } catch (e) {
      console.log(`  logs nog niet beschikbaar (${e.message})`);
    }
    if (/run is still in progress|still in progress/i.test(log) || (!log.trim() && lopend.length > 0)) {
      console.log("  run loopt nog, logs nog niet beschikbaar");
    } else if (log.trim()) {
      console.log(`  eerste fout: ${firstError(log) ?? "(geen foutregel herkend; zie de log)"}`);
      const tests = failingTests(log);
      for (const t of tests.slice(0, MAX_REGELS)) console.log(`  test: ${t.name}${t.cause ? `  <- ${t.cause}` : ""}`);
      if (tests.length > MAX_REGELS) console.log(`  ... en ${tests.length - MAX_REGELS} meer falende tests`);
    }

    if (/mutation|pitest/i.test(`${check.workflow} ${check.name}`) && !pitestGedaan.has(runId)) {
      pitestGedaan.add(runId);
      const xml = pitestRapport(runId);
      if (xml) toonPitest(xml);
      else console.log("  pitest-rapport (artefact pitest-report) niet beschikbaar");
    }
    console.log(`  details: ${check.link}`);
  }
}

main().catch((error) => {
  console.error(error.message);
  process.exit(1);
});
