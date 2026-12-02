import { test } from "node:test";
import assert from "node:assert/strict";
import { bijnaVerlopen, controleerAllowlist, MAX_DAGEN } from "./grype-allowlist-check.mjs";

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

const ZONDER = `ignore:
  - package:
      name: guava
`;

test("een item dat met package begint, zonder reden of datum, faalt", () => {
  const fouten = controleerAllowlist(ZONDER, VANDAAG);
  assert.equal(fouten.length, 2);
});

test("een item dat met fix-state begint, zonder package, reden of datum, faalt", () => {
  assert.equal(controleerAllowlist("ignore:\n  - fix-state: unknown\n", VANDAAG).length, 3);
});

test("een uitzondering zonder package-sectie faalt, ook met reden en datum", () => {
  const tekst = "ignore:\n  # Reden: geen fix.\n  # Vervalt: 2027-01-31\n  - vulnerability: CVE-2026-9\n";
  const fouten = controleerAllowlist(tekst, VANDAAG);
  assert.equal(fouten.length, 1);
  assert.match(fouten[0], /CVE-2026-9.*package/);
});

const datumNa = (dagen) => new Date(VANDAAG.getTime() + dagen * 24 * 60 * 60 * 1000).toISOString().slice(0, 10);

test("een vervaldatum precies op de maximale termijn is geldig", () => {
  assert.deepEqual(controleerAllowlist(GELDIG.replace("2027-01-31", datumNa(MAX_DAGEN)), VANDAAG), []);
});

test("een vervaldatum verder dan de maximale termijn faalt", () => {
  const fouten = controleerAllowlist(GELDIG.replace("2027-01-31", datumNa(MAX_DAGEN + 1)), VANDAAG);
  assert.equal(fouten.length, 1);
  assert.match(fouten[0], /GHSA-xxph-c9ww-hj94.*meer dan 90 dagen/);
});

test("bijnaVerlopen meldt een uitzondering binnen het venster, niet daarbuiten of verlopen", () => {
  assert.equal(bijnaVerlopen(GELDIG, 61, VANDAAG).length, 1);
  assert.match(bijnaVerlopen(GELDIG, 61, VANDAAG)[0], /GHSA-xxph-c9ww-hj94.*2027-01-31.*60 dagen/);
  assert.deepEqual(bijnaVerlopen(GELDIG, 59, VANDAAG), []);
  assert.deepEqual(bijnaVerlopen(GELDIG.replace("2027-01-31", "2026-12-01"), 61, VANDAAG), []);
});

test("een item met vulnerability als tweede sleutel telt en noemt dat id", () => {
  const fouten = controleerAllowlist("ignore:\n  - package:\n      name: x\n    vulnerability: CVE-2026-7\n", VANDAAG);
  assert.equal(fouten.length, 2);
  assert.ok(fouten.every((f) => f.startsWith("CVE-2026-7:")));
});

test("een item met een andere eerste sleutel en reden plus datum is geldig", () => {
  const tekst = "ignore:\n  # Reden: geen fix.\n  # Vervalt: 2027-01-31\n  - package:\n      name: x\n";
  assert.deepEqual(controleerAllowlist(tekst, VANDAAG), []);
});

test("lijsten in een uitzondering tellen niet als eigen uitzondering", () => {
  const tekst = `ignore:
  # Reden: alleen dit pakket.
  # Vervalt: 2027-01-31
  - vulnerability: CVE-2026-8
    package:
      type: [a, b]
    match:
      - x
`;
  assert.deepEqual(controleerAllowlist(tekst, VANDAAG), []);
});

test("lijsten buiten ignore worden niet getoetst", () => {
  assert.deepEqual(controleerAllowlist("ignore: []\nfail-on-severity: high\nother:\n  - x\n", VANDAAG), []);
});
