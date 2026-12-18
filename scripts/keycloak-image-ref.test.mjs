import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { COMPOSE, keycloakImageRef } from "./keycloak-image-ref.mjs";

const DIGEST = `sha256:${"a".repeat(64)}`;

describe("keycloakImageRef", () => {
  it("leest versie en digest uit een image-regel met standaardwaarde", () => {
    const tekst = `image: \${NL_PORTAL_KEYCLOAK_IMAGE:-quay.io/keycloak/keycloak:26.8.2@${DIGEST}}`;
    assert.equal(keycloakImageRef(tekst), `quay.io/keycloak/keycloak:26.8.2@${DIGEST}`);
  });

  it("weigert een image zonder digest", () => {
    assert.throws(() => keycloakImageRef("image: quay.io/keycloak/keycloak:26.8.2"), /digest/);
  });

  it("weigert latest", () => {
    assert.throws(() => keycloakImageRef(`image: quay.io/keycloak/keycloak:latest@${DIGEST}`), /latest/);
  });

  it("vindt een geldige referentie in de echte compose", () => {
    assert.match(keycloakImageRef(readFileSync(COMPOSE, "utf8")), /^quay\.io\/keycloak\/keycloak:\d+\.\d+\.\d+@sha256:[a-f0-9]{64}$/);
  });
});
