#!/usr/bin/env node
// Geeft de vaste referentie van het standaard Keycloak-image (ADR 0034) uit docker-compose/compose.yaml: `quay.io/keycloak/keycloak:<versie>@sha256:<digest>`.
// Dat bestand is de enige plek waar versie en digest staan; Renovate bumpt ze daar, en de mise-taken (keycloak:image, de imagescan) en de
// integratietest lezen ze via dit script. Faalt als de referentie ontbreekt, op `latest` staat of niet op digest is vastgezet.
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

export const COMPOSE = join(dirname(fileURLToPath(import.meta.url)), "..", "docker-compose", "compose.yaml");
const REFERENTIE = /(quay\.io\/keycloak\/keycloak):([^@\s"'}]+)@(sha256:[a-f0-9]{64})/;

/** Haalt de gepinde Keycloak-referentie uit de tekst van een compose-bestand; gooit als die er niet staat. */
export function keycloakImageRef(tekst) {
  const m = REFERENTIE.exec(tekst);
  if (!m) throw new Error("geen quay.io/keycloak/keycloak:<versie>@sha256:<digest> gevonden: het standaardimage moet op versie én digest staan");
  if (m[2] === "latest") throw new Error("het Keycloak-image staat op latest; zet een vaste versie");
  return `${m[1]}:${m[2]}@${m[3]}`;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  try {
    console.log(keycloakImageRef(readFileSync(COMPOSE, "utf8")));
  } catch (e) {
    console.error(`keycloak-image-ref: ${e.message}`);
    process.exit(1);
  }
}
