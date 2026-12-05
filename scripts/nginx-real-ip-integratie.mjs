#!/usr/bin/env node
// Integratietoets (vereist Docker) voor #812: bewijst met de echte nginx van het frontend-image dat real-ip.sh het adres van de burger uit
// X-Forwarded-For haalt, dat een niet-vertrouwde verbinding X-Forwarded-For niet kan vervalsen, en dat de gegenereerde config door `nginx -t` komt.
// De nginx-versie volgt de FROM-regel van frontend/Dockerfile. Draai via `mise run frontend:nginx-real-ip-integratie`; niet in de standaard unit-taak.

import { execFileSync } from "node:child_process";
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const image = readFileSync(join(root, "frontend/Dockerfile"), "utf8").match(/^FROM (nginx:\S+) AS image$/m)[1];
const docker = (...args) => execFileSync("docker", args, { encoding: "utf8", stdio: ["ignore", "pipe", "pipe"] }).trim();

const werkmap = mkdtempSync(join(tmpdir(), "real-ip-it-"));
const siteConf = join(werkmap, "default.conf");
// Eén server die het adres teruggeeft dat de proxy-locations als X-Forwarded-For zouden doorgeven.
writeFileSync(siteConf, 'server {\n  listen 8081;\n  location / { return 200 "$remote_addr"; }\n}\n');

/** Start een nginx met de gegeven lijst vertrouwde proxy's en geeft het adres terug dat de server ziet bij een verzoek met de gegeven X-Forwarded-For. */
function vraagAdres(vertrouwd, xff) {
  const naam = `real-ip-it-${process.pid}-${Math.random().toString(36).slice(2, 8)}`;
  try {
    docker("create", "--name", naam, "-e", `NL_PORTAL_FRONTEND_TRUSTED_PROXIES=${vertrouwd}`, image);
    docker("cp", join(root, "frontend/packages/app/real-ip.sh"), `${naam}:/docker-entrypoint.d/25-real-ip.sh`);
    docker("cp", siteConf, `${naam}:/etc/nginx/conf.d/default.conf`);
    docker("start", naam);
    for (let poging = 0; poging < 30; poging++) {
      try {
        return docker("exec", naam, "wget", "-qO-", ...(xff ? ["--header", `X-Forwarded-For: ${xff}`] : []), "http://127.0.0.1:8081/");
      } catch {
        execFileSync("node", ["-e", "setTimeout(()=>{},500)"]);
      }
    }
    throw new Error(`nginx werd niet bereikbaar: ${docker("logs", naam)}`);
  } finally {
    try { docker("rm", "-f", naam); } catch { /* opruimen mag falen */ }
  }
}

let fouten = 0;
function verwacht(omschrijving, werkelijk, verwacht) {
  const ok = werkelijk === verwacht;
  console.log(`${ok ? "ok  " : "FOUT"} ${omschrijving}: ${werkelijk}${ok ? "" : ` (verwacht ${verwacht})`}`);
  if (!ok) fouten++;
}

try {
  console.log(`nginx-image: ${image}`);
  // Het verzoek komt van 127.0.0.1 (docker exec in dezelfde container), dus de "ingress" is 127.0.0.1.
  verwacht("vertrouwde proxy: de burger uit X-Forwarded-For", vraagAdres("127.0.0.0/8", "203.0.113.9"), "203.0.113.9");
  verwacht("vertrouwde proxy: een door de client voorgevoegde keten telt niet (rechts naar links)", vraagAdres("127.0.0.0/8", "6.6.6.6, 203.0.113.9"), "203.0.113.9");
  verwacht("geen vertrouwde proxy: X-Forwarded-For is niet te vervalsen", vraagAdres("", "6.6.6.6"), "127.0.0.1");
  verwacht("andere vertrouwde proxy: het adres van de verbinding telt", vraagAdres("10.0.0.0/8", "6.6.6.6"), "127.0.0.1");
} finally {
  rmSync(werkmap, { recursive: true, force: true });
}
if (fouten > 0) {
  console.error(`${fouten} controle(s) mislukt`);
  process.exit(1);
}
