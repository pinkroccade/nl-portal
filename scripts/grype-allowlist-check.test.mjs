import { test } from "node:test";
import assert from "node:assert/strict";
import { controleerAllowlist } from "./grype-allowlist-check.mjs";

const VANDAAG = new Date("2026-12-02T12:00:00Z");

const GELDIG = `ignore:
  # Reden: alleen uitbuitbaar via onvertrouwde deserialisatie, die hier niet voorkomt.
  # Vervalt: 2027-01-31
  - vulnerability: GHSA-xxph-c9ww-hj94
    package:
      name: guava
`;

test("een lege allowlist is geldig", () => {
  assert.deepEqual(controleerAllowlist("ignore: []\n", VANDAAG), []);
});

test("een uitzondering met reden en vervaldatum in de toekomst is geldig", () => {
  assert.deepEqual(controleerAllowlist(GELDIG, VANDAAG), []);
});

test("een verlopen uitzondering faalt", () => {
  const fouten = controleerAllowlist(GELDIG.replace("2027-01-31", "2026-12-01"), VANDAAG);
  assert.equal(fouten.length, 1);
  assert.match(fouten[0], /GHSA-xxph-c9ww-hj94.*verlopen/);
});

test("de vervaldatum zelf telt nog mee", () => {
  assert.deepEqual(controleerAllowlist(GELDIG.replace("2027-01-31", "2026-12-02"), VANDAAG), []);
});

test("een uitzondering zonder vervaldatum faalt", () => {
  const fouten = controleerAllowlist(GELDIG.replace("  # Vervalt: 2027-01-31\n", ""), VANDAAG);
  assert.equal(fouten.length, 1);
  assert.match(fouten[0], /vervaldatum/);
});

test("een uitzondering zonder reden faalt", () => {
  const fouten = controleerAllowlist(GELDIG.replace(/ {2}# Reden:.*\n/, ""), VANDAAG);
  assert.equal(fouten.length, 1);
  assert.match(fouten[0], /reden/);
});

test("een datum die geen echte datum is faalt", () => {
  const fouten = controleerAllowlist(GELDIG.replace("2027-01-31", "2027-02-31"), VANDAAG);
  assert.equal(fouten.length, 1);
  assert.match(fouten[0], /vervaldatum/);
});

test("het commentaarblok van een eerdere uitzondering telt niet mee voor de volgende", () => {
  const tekst = `${GELDIG}  - vulnerability: CVE-2026-1
    package:
      name: x
`;
  const fouten = controleerAllowlist(tekst, VANDAAG);
  assert.equal(fouten.length, 2); // geen reden en geen vervaldatum
  assert.ok(fouten.every((f) => f.startsWith("CVE-2026-1:")));
});

test("CRLF-regeleinden werken", () => {
  assert.deepEqual(controleerAllowlist(GELDIG.replace(/\n/g, "\r\n"), VANDAAG), []);
});
