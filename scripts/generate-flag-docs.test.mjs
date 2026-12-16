import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { MEEGELEVERD } from "./check-flag-files.mjs";
import { DOC, START, EINDE, renderFlagTabel, vervangBlok } from "./generate-flag-docs.mjs";

const bestand = {
  flags: {
    "permission.x.enabled": {
      state: "ENABLED",
      variants: { on: true, off: false },
      defaultVariant: "off",
      metadata: { owner: "platformteam", type: "permission", description: "Zet x aan | uit." },
    },
    "release.y.nieuw": {
      state: "ENABLED",
      variants: { on: true, off: false },
      defaultVariant: "on",
      metadata: { owner: "team-y", type: "release", expires: "2027-03-01", description: "Nieuwe y." },
    },
  },
};

test("de tabel toont per flag type, standaard, eigenaar, vervaldatum en beschrijving, gesorteerd op sleutel", () => {
  assert.equal(
    renderFlagTabel(bestand),
    [
      "| Flag | Type | Standaard | Eigenaar | Vervalt | Beschrijving |",
      "|---|---|---|---|---|---|",
      "| `permission.x.enabled` | permission | uit | platformteam | nooit | Zet x aan \\| uit. |",
      "| `release.y.nieuw` | release | aan | team-y | 2027-03-01 | Nieuwe y. |",
    ].join("\n"),
  );
});

test("vervangBlok vervangt alleen wat tussen de markeringen staat", () => {
  const doc = `voor\n${START}\noud\n${EINDE}\nna\n`;
  assert.equal(vervangBlok(doc, "nieuw"), `voor\n${START}\nnieuw\n${EINDE}\nna\n`);
});

test("een document zonder markeringen wordt geweigerd", () => {
  assert.throws(() => vervangBlok("niets", "x"), /markering/);
});

test("de flagreferentie in de site is actueel met het meegeleverde flagbestand", () => {
  const doc = readFileSync(DOC, "utf8");
  const verwacht = vervangBlok(doc, renderFlagTabel(JSON.parse(readFileSync(MEEGELEVERD, "utf8"))));
  assert.equal(doc.replace(/\r\n/g, "\n"), verwacht.replace(/\r\n/g, "\n"), "draai `mise run docs:flags` en commit het resultaat");
});

test("vervangBlok bewaart de regeleinden van het document (CRLF blijft CRLF)", () => {
  const doc = `voor\r\n${START}\r\noud\r\n${EINDE}\r\nna\r\n`;
  const nieuw = vervangBlok(doc, "a\nb");
  assert.equal(nieuw, `voor\r\n${START}\r\na\r\nb\r\n${EINDE}\r\nna\r\n`);
});
