// Pure tekstbewerking op helm/nl-portal/Chart.yaml voor de koppeling van de chart aan de release (#610).
// Bewust geen YAML-parser: alleen de regels `version`, `appVersion` en de image-tags in de
// `artifacthub.io/images`-annotatie veranderen; commentaar en opmaak blijven staan.

const SEMVER = /^(\d+)\.(\d+)\.(\d+)$/;

export function bumpChartMinor(version) {
  const m = SEMVER.exec(version);
  if (!m) throw new Error(`"${version}" is geen geldige SemVer-versie (X.Y.Z).`);
  return `${m[1]}.${Number(m[2]) + 1}.0`;
}

export function updateChartForRelease(text, appVersion) {
  const versionLine = /^version: *"?([^"\s]+)"?[ \t]*$/m.exec(text);
  if (!versionLine) throw new Error("Chart.yaml heeft geen regel `version:`.");
  if (!/^appVersion: /m.test(text)) throw new Error("Chart.yaml heeft geen regel `appVersion:`.");
  const chartVersion = bumpChartMinor(versionLine[1]);
  const updated = text
    .replace(/^version: .*$/m, `version: ${chartVersion}`)
    .replace(/^appVersion: .*$/m, `appVersion: "${appVersion}"`)
    .replace(/^(\s+image: ghcr\.io\/pinkroccade\/nl-portal-(?:backend|frontend)):\S+$/gm, `$1:${appVersion}`);
  return { text: updated, chartVersion };
}

export function isNieuwereVersie(candidate, current) {
  const parse = (v) => {
    const m = SEMVER.exec(v);
    if (!m) throw new Error(`"${v}" is geen geldige SemVer-versie (X.Y.Z).`);
    return m.slice(1).map(Number);
  };
  const a = parse(candidate);
  const b = parse(current);
  for (let i = 0; i < 3; i++) if (a[i] !== b[i]) return a[i] > b[i];
  return false;
}

// Bij een promotie schuift appVersion alleen vooruit: een oudere patch (hotfix op een vorige lijn) laat de chart staan,
// net als `latest` (ADR 0019, besluit 7).
export function planChartBump(text, releaseVersion) {
  const current = /^appVersion: *"?([^"\s]+)"?[ \t]*$/m.exec(text)?.[1];
  if (!current) throw new Error("Chart.yaml heeft geen regel `appVersion:`.");
  if (!isNieuwereVersie(releaseVersion, current)) {
    return { bump: false, reason: `Release ${releaseVersion} is niet nieuwer dan appVersion ${current}; de chart blijft ongewijzigd.` };
  }
  return { bump: true, ...updateChartForRelease(text, releaseVersion) };
}

// De chart-CHANGELOG loopt oplopend; een bestaande sectie voor deze chartversie blijft ongemoeid.
export function voegChartChangelogToe(changelog, chartVersion, appVersion) {
  if (changelog.split("\n").some((line) => line.trim() === `## ${chartVersion}`)) return changelog;
  const section = [
    `## ${chartVersion}`,
    "",
    `De standaard image-tag (\`appVersion\`) is nu ${appVersion}: de gepromoveerde release. Geen wijziging in de values of het contract.`,
    "",
  ].join("\n");
  return `${changelog.replace(/\n*$/, "\n")}\n${section}`;
}
