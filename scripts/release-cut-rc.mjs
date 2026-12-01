#!/usr/bin/env node
// `mise run release:cut-rc` - see site/development/adr/0004-changelog-release-proces.md.
// Vervalt met het rc-model (#609); de versie komt sinds #608 uit de tags (`version.txt` bestaat niet meer).
//
// Computes the next SemVer version from the Conventional Commits merged since the previous
// release tag, updates CHANGELOG.md and the chart, and commits them on a new rc/<version>
// branch cut from the line you currently have checked out: "main" for a regular release, or a
// "release/<major>.x" line for a hotfix (falling back to the local branch if there's no "origin"
// remote, which is only the case in tests/scratch checkouts). Does not push - that stays a
// deliberate, separate step for the releaser.
//
// Optional: "--version X.Y.Z" forces the version instead of deriving it from the commits (first release,
// or a release without feat/fix commits). The changelog still lists every user-facing commit since the
// previous tag, or since the start of history when there is none.

import { writeFileSync } from "node:fs";
import { categorize, renderSection, insertSection } from "./lib/changelog.mjs";
import { git, tryGit, vorigeTag, commitsSinds } from "./lib/git-versie.mjs";
import { updateChartForRelease } from "./lib/helm-chart.mjs";
import { volgendeVersie } from "./lib/versie.mjs";

const CHART_PATH = "helm/nl-portal/Chart.yaml";

function assertCleanWorkingTree() {
  const status = git(["status", "--porcelain"]);
  if (status) {
    throw new Error(
      "Working tree is not clean - commit, stash, or discard changes before cutting a release candidate.",
    );
  }
}

const RELEASE_LINE = /^release\/\d+\.x$/;

function currentBranch() {
  return git(["rev-parse", "--abbrev-ref", "HEAD"]);
}

function resolveBaseRef() {
  const branch = currentBranch();
  if (branch !== "main" && !RELEASE_LINE.test(branch)) {
    throw new Error(
      `release:cut-rc must be run from "main" or a "release/<major>.x" line, not "${branch}".`,
    );
  }
  tryGit(["fetch", "origin", branch, "--quiet"]);
  return tryGit(["rev-parse", "--verify", `origin/${branch}`]) ? `origin/${branch}` : branch;
}

function readFileAtRef(ref, path) {
  return tryGit(["show", `${ref}:${path}`]);
}

function readChartVersion(text) {
  return /^version: *"?([^"\s]+)/m.exec(text)[1];
}

const SEMVER = /^\d+\.\d+\.\d+$/;

// Returns the forced version, or null when --version is absent. Throws on a missing or malformed value.
function parseVersionArg(argv) {
  const index = argv.indexOf("--version");
  if (index === -1) return null;
  const value = argv[index + 1];
  if (!value || !SEMVER.test(value)) {
    throw new Error(`"${value ?? ""}" is geen geldige SemVer-versie (verwacht X.Y.Z, zonder v-prefix).`);
  }
  return value;
}

function main() {
  const forcedVersion = parseVersionArg(process.argv.slice(2));
  assertCleanWorkingTree();
  const baseRef = resolveBaseRef();
  const latestTag = vorigeTag(baseRef);
  const commits = commitsSinds(latestTag, baseRef);

  const { bump, versie } = volgendeVersie(latestTag, commits);
  if (bump === "none" && !forcedVersion) {
    console.log(
      `No feat/fix/refactor/perf/breaking commits since ${latestTag ?? "the start of history"} on ${baseRef} - nothing to release.`,
    );
    process.exitCode = 1;
    return;
  }
  const nextVersion = forcedVersion ?? versie;

  const date = new Date().toISOString().slice(0, 10);
  const section = renderSection(nextVersion, date, categorize(commits));
  const existingChangelog = readFileAtRef(baseRef, "CHANGELOG.md");
  const newChangelog = insertSection(existingChangelog, section);

  const branch = `rc/${nextVersion}`;
  if (tryGit(["rev-parse", "--verify", "--quiet", `refs/heads/${branch}`])) {
    throw new Error(`De branch ${branch} bestaat al.`);
  }
  // De chart krijgt bij elke release een eigen, hogere versie met appVersion = de nieuwe appversie.
  const existingChart = readFileAtRef(baseRef, CHART_PATH);
  const chart = existingChart ? updateChartForRelease(existingChart, nextVersion) : null;

  git(["switch", "-c", branch, baseRef]);

  writeFileSync("CHANGELOG.md", newChangelog);

  const files = ["CHANGELOG.md"];
  if (chart) {
    writeFileSync(CHART_PATH, chart.text);
    files.push(CHART_PATH);
  }

  git(["add", ...files]);
  git(["commit", "-m", `chore(release): ${nextVersion}`]);

  console.log(`Cut ${branch} (${latestTag ?? "none"} -> ${nextVersion}, bump: ${forcedVersion ? "forced" : bump}).`);
  if (chart) console.log(`Chart nl-portal: appVersion ${nextVersion}, chart ${readChartVersion(existingChart)} -> ${chart.chartVersion}.`);
  console.log("");
  console.log(section.trimEnd());
  console.log("");
  console.log(`Review the above, then: git push -u origin ${branch}`);
  console.log("and dispatch build-and-publish-release-candidate.yml from that branch.");
}

main();
