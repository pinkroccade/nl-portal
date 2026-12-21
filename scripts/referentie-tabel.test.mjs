import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { resolve, dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { BRON, DOC, START, EINDE, cel, controleer, renderBlok, renderEnums, renderVelden, standaardTekst, typeTekst, vervangBlok } from "./referentie-tabel.mjs";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");

const voorbeeld = {
  versie: 1,
  velden: [
    { pad: "domeinen", type: { soort: "lijst", element: "string" }, verplicht: true, heeftStandaard: false, nietErfbaar: false, omschrijving: "De hostnamen | in kleine letters." },
    { pad: "inlogmiddelen", type: { soort: "lijst", element: { soort: "enum", enum: "Inlogmiddel" } }, verplicht: false, heeftStandaard: true, nietErfbaar: true, omschrijving: null },
    { pad: "sessie.inactiviteit", type: { soort: "duur" }, verplicht: false, heeftStandaard: true, standaard: "PT15M", nietErfbaar: false, omschrijving: "Duur." },
  ],
  enums: [
    {
      naam: "Inlogmiddel",
      waarden: [
        { naam: "DIGID", omschrijving: null, spelling: "digid" },
        { naam: "GEEN_STATUS", omschrijving: "Zonder <spelling>.", spelling: null },
      ],
    },
  ],
};

test("typeTekst beschrijft lijsten, maps en enums", () => {
  assert.equal(typeTekst({ soort: "map", sleutel: "string", waarde: "object" }), "map van string naar object");
  assert.equal(typeTekst(voorbeeld.velden[1].type), "lijst van [Inlogmiddel](#enum-inlogmiddel)");
});

test("de veldtabel toont verplicht en niet erfbaar als ja/nee en de standaardwaarde zoals in het tenantbestand", () => {
  assert.equal(
    renderVelden(voorbeeld.velden),
    [
      "| Pad | Type | Verplicht | Standaard | Niet erfbaar | Omschrijving |",
      "|---|---|---|---|---|---|",
      "| `domeinen` | lijst van string | ja | — | nee | De hostnamen \\| in kleine letters. |",
      "| `inlogmiddelen` | lijst van [Inlogmiddel](#enum-inlogmiddel) | nee | ja, zie omschrijving | ja |  |",
      "| `sessie.inactiviteit` | duur | nee | `\"PT15M\"` | nee | Duur. |",
    ].join("\n"),
  );
});

test("standaardTekst toont een waarde als JSON in code, een standaard zonder waarde als ja en een veld zonder standaard als streepje", () => {
  assert.equal(standaardTekst({ heeftStandaard: false }), "—");
  assert.equal(standaardTekst({ heeftStandaard: true }), "ja, zie omschrijving");
  assert.equal(standaardTekst({ heeftStandaard: true, standaard: null }), "niet ingesteld");
  assert.equal(standaardTekst({ heeftStandaard: true, standaard: "a`b" }), "`\"a\\u0060b\"`");
  assert.equal(standaardTekst({ heeftStandaard: true, standaard: 5 }), "`5`");
  assert.equal(standaardTekst({ heeftStandaard: true, standaard: false }), "`false`");
  assert.equal(standaardTekst({ heeftStandaard: true, standaard: [] }), "`[]`");
  assert.equal(standaardTekst({ heeftStandaard: true, standaard: { a: "x|y" } }), "`{\"a\":\"x\\|y\"}`");
  assert.equal(standaardTekst({ heeftStandaard: true, standaard: "{{ x }}" }), "`\"{ { x }}\"`");
});

test("een enumwaarde zonder spelling krijgt een streepje, met spelling de tenantbestandsvorm", () => {
  const tekst = renderEnums(voorbeeld.enums);
  assert.match(tekst, /\| `digid` \| `DIGID` \|  \|/);
  assert.match(tekst, /\| — \| `GEEN_STATUS` \| Zonder &lt;spelling&gt;\. \|/);
});

test("cel laat code staan en maakt HTML, interpolatie en Markdown-opmaak onschadelijk", () => {
  assert.equal(cel("a <b> `x<y|z>` {{ q }}"), "a &lt;b&gt; `x<y\\|z>` { { q }}");
  assert.equal(cel("a*b_c\\d"), "a\\*b\\_c\\\\d");
});

test("een KDoc-verwijzing wordt code, een Markdown-link blijft staan", () => {
  assert.equal(cel("geeft [STANDAARD_CLIENT_ID] of [Klasse.veld]."), "geeft `STANDAARD_CLIENT_ID` of `Klasse.veld`.");
  assert.equal(cel("zie [tekst](url)"), "zie [tekst](url)");
});

test("de volgorde is vast: velden op pad, enums op naam, ongeacht de volgorde in de invoer", () => {
  const omgekeerd = { versie: 1, velden: [...voorbeeld.velden].reverse(), enums: [...voorbeeld.enums].reverse() };
  assert.equal(renderBlok(omgekeerd), renderBlok(voorbeeld));
  const paden = renderVelden(voorbeeld.velden).split("\n").slice(2).map((r) => r.split("`")[1]);
  assert.deepEqual(paden, [...paden].sort());
});

test("vervangBlok vervangt alleen wat tussen de markeringen staat en weigert een document zonder markeringen", () => {
  assert.equal(vervangBlok(`voor\n${START}\noud\n${EINDE}\nna\n`, "nieuw"), `voor\n${START}\nnieuw\n${EINDE}\nna\n`);
  assert.throws(() => vervangBlok("niets", "x"), /markering/);
});

test("controleer faalt bij een afwijkende tabel en slaagt bij een actuele", () => {
  const actueel = `x\n${START}\n${renderBlok(voorbeeld)}\n${EINDE}\n`;
  assert.equal(controleer(actueel, voorbeeld), null);
  assert.match(controleer(actueel.replace("| ja | — | nee", "| nee | — | nee"), voorbeeld), /docs:referentie/);
  const gewijzigd = structuredClone(voorbeeld);
  gewijzigd.velden[0].verplicht = false;
  assert.match(controleer(actueel, gewijzigd), /niet actueel/);
});

test("de referentietabel in de site is actueel met referentie.json", () => {
  const referentie = JSON.parse(readFileSync(resolve(ROOT, BRON), "utf8"));
  const md = readFileSync(resolve(ROOT, DOC), "utf8").replace(/\r\n/g, "\n");
  assert.equal(controleer(md, referentie), null, "draai `mise run docs:referentie` en commit het resultaat");
});
