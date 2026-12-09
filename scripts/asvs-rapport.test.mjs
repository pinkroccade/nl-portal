import { test } from "node:test";
import assert from "node:assert/strict";
import { join } from "node:path";
import { ERNSTEN, STATUSSEN, asvsRapportBijwerken, renderRapport } from "./asvs-rapport.mjs";

const ROOT = "/repo";
const PAGINA = join(ROOT, "site/compliance/asvs-5-verificatierapport-bff.md");
const AANTALLEN = join(ROOT, "docs/asvs-bff-aantallen.json");
const DATABESTAND = join(ROOT, "docs/asvs-bff.json");
const VERMELDING =
  "Gegenereerd uit docs/asvs-bff.json via mise run compliance:asvs-bijwerken; wijzig het databestand, niet deze pagina";
const issueLink = (n) => `[#${n}](https://github.com/pinkroccade/nl-portal/issues/${n})`;

function eis(over = {}) {
  return {
    id: "3.3.1",
    hoofdstuk: "V3",
    niveau: 1,
    status: "voldoet",
    bewijs: "BEWIJS 3.3.1",
    toetsdatum: "2026-12-03",
    toetscommit: "d1b4bac26",
    ...over,
  };
}

function data(eisen) {
  return { stand: { tag: "main", commit: "d1b4bac26", datum: "2026-12-03" }, eisen };
}

const GEEN_BORD = { gelezen: false };
const LEEG_BORD = { gelezen: true, draftItems: [] };
const rij = (pagina, begin) => pagina.split("\n").find((l) => l.startsWith(begin));

test("kop: H1, ondertitel, generatievermelding en Stand, zonder frontmatter", () => {
  const { pagina } = renderRapport(data([eis()]), {}, GEEN_BORD);
  assert.ok(pagina.startsWith("# OWASP ASVS 5.0\n\nVerificatierapport: gedeelde runtime met BFF\n"));
  assert.ok(pagina.includes(VERMELDING));
  assert.match(pagina, /\*\*Stand:\*\*.*`main`.*`d1b4bac26`.*2026-12-03/);
  // De vermelding en de Stand staan vóór het eerste onderwerp.
  const eersteOnderwerp = pagina.indexOf("\n## ");
  assert.ok(pagina.indexOf(VERMELDING) < eersteOnderwerp);
  assert.ok(pagina.indexOf("**Stand:**") < eersteOnderwerp);
  assert.ok(pagina.endsWith("\n"));
});

test("een gesloten issue maakt voldoet-niet, gedeeltelijk of niet-geverifieerd te herbeoordelen, nooit voldoet", () => {
  for (const status of ["voldoet-niet", "gedeeltelijk", "niet-geverifieerd"]) {
    const { pagina, aantallen } = renderRapport(
      data([eis({ id: "2.4.1", hoofdstuk: "V2", niveau: 2, status, issue: 795, ernst: "hoog", bewijs: "BEWIJS" })]),
      { 795: "CLOSED" },
      GEEN_BORD,
    );
    assert.equal(rij(pagina, "| 2.4.1"), "| 2.4.1 | L2 | Te herbeoordelen | - | - |", status);
    assert.equal(rij(pagina, "| Voldoet |"), "| Voldoet | 0 |", status);
    assert.equal(rij(pagina, "| Te herbeoordelen |"), "| Te herbeoordelen | 1 |", status);
    assert.equal(aantallen.teHerbeoordelen, 1, status);
    assert.equal(aantallen.perErnst.hoog, null, "een te herbeoordelen eis is geen open punt");
  }
});

test("een eis die niet voldoet toont alleen het id, het niveau en de status", () => {
  for (const status of ["voldoet-niet", "gedeeltelijk", "niet-geverifieerd", "te-herbeoordelen"]) {
    const { pagina } = renderRapport(
      data([eis({ id: "2.4.1", niveau: 2, status, bewijs: "GEHEIM-BEWIJS", afwijking: "GEHEIM-AFWIJKING", issue: 795, ernst: "hoog" })]),
      { 795: status === "te-herbeoordelen" ? "CLOSED" : "OPEN" },
      GEEN_BORD,
    );
    assert.ok(!pagina.includes("GEHEIM-BEWIJS"), status);
    assert.ok(!pagina.includes("GEHEIM-AFWIJKING"), status);
    assert.ok(!pagina.includes("795"), status);
    assert.ok(!pagina.includes("/issues/"), status);
  }
});

test("een eis die voldoet toont het bewijs en een vastgelegde afwijking", () => {
  const { pagina } = renderRapport(
    data([eis({ bewijs: "a | b", afwijking: "AFWIJKING" }), eis({ id: "6.3.3", hoofdstuk: "V6", niveau: 3, status: "niet-van-toepassing", bewijs: undefined, afwijking: "ADR 0022 besluit 12" })]),
    {},
    GEEN_BORD,
  );
  assert.equal(rij(pagina, "| 3.3.1"), "| 3.3.1 | L1 | Voldoet | a \\| b | AFWIJKING |");
  assert.equal(rij(pagina, "| 6.3.3"), "| 6.3.3 | L3 | Niet van toepassing | - | ADR 0022 besluit 12 |");
});

test("een eis die voldoet met een gesloten issue staat met toetsdatum en issue-link onder Opgeloste punten", () => {
  const { pagina, aantallen } = renderRapport(
    data([eis({ issue: 796, ernst: "midden" }), eis({ id: "2.4.1", hoofdstuk: "V2", niveau: 2, status: "voldoet-niet", issue: 795, ernst: "hoog" })]),
    { 796: "CLOSED", 795: "OPEN" },
    GEEN_BORD,
  );
  assert.equal(rij(pagina, "| 3.3.1 | 2026-12-03"), `| 3.3.1 | 2026-12-03 | ${issueLink(796)} |`);
  // Het bewijs staat bij de eis; het issue van een open punt staat nergens.
  assert.ok(pagina.includes("| 3.3.1 | L1 | Voldoet | BEWIJS 3.3.1 | - |"));
  assert.ok(!pagina.includes(issueLink(795)));
  assert.equal(aantallen.teHerbeoordelen, 0);
});

test("een eis met een open issue telt als open punt, per ernst en per hoofdstuk, alleen als aantal", () => {
  const { pagina, aantallen } = renderRapport(
    data([eis({ id: "2.4.1", hoofdstuk: "V2", niveau: 2, status: "voldoet-niet", issue: 795, ernst: "hoog" })]),
    { 795: "OPEN" },
    LEEG_BORD,
  );
  assert.equal(aantallen.perErnst.hoog, 1);
  assert.equal(aantallen.perHoofdstuk.V2, 1);
  assert.equal(rij(pagina, "| Hoog |"), "| Hoog | 1 |");
  assert.equal(rij(pagina, "| V2 |"), "| V2 | 1 |");
  // Het onderwerp Open punten bevat geen eisnummer of issue.
  const openPunten = pagina.slice(pagina.indexOf("## Open punten"), pagina.indexOf("## Toetsing per eis"));
  assert.ok(!openPunten.includes("2.4.1"));
  assert.ok(!openPunten.includes("795"));
});

test("draft items van het bord tellen mee per ernst en per hoofdstuk", () => {
  const bord = {
    gelezen: true,
    draftItems: [
      { ernst: "laag", hoofdstuk: "V3" },
      { ernst: "laag", hoofdstuk: "V16" },
    ],
  };
  const { pagina, aantallen } = renderRapport(
    data([eis({ id: "2.4.1", hoofdstuk: "V2", niveau: 2, status: "voldoet-niet", issue: 795, ernst: "hoog" })]),
    { 795: "OPEN" },
    bord,
  );
  assert.equal(aantallen.bordGelezen, true);
  assert.deepEqual(aantallen.perErnst, { kritiek: 0, hoog: 1, midden: 0, laag: 2 });
  assert.deepEqual(aantallen.perHoofdstuk, { V2: 1, V3: 1, V16: 1 });
  assert.equal(rij(pagina, "| **Totaal** | **3** |"), "| **Totaal** | **3** |");
});

test("is het bord niet gelezen, dan staat dat in de pagina en zijn de aantallen onbekend, niet nul", () => {
  const { pagina, aantallen } = renderRapport(
    data([eis({ id: "2.4.1", hoofdstuk: "V2", niveau: 2, status: "voldoet-niet", issue: 795, ernst: "hoog" })]),
    { 795: "OPEN" },
    GEEN_BORD,
  );
  assert.match(pagina, /bord is niet meegenomen/i);
  assert.equal(aantallen.bordGelezen, false);
  assert.deepEqual(aantallen.perErnst, { kritiek: null, hoog: null, midden: null, laag: null });
  assert.deepEqual(aantallen.perHoofdstuk, { V2: null });
  assert.equal(rij(pagina, "| Hoog |"), "| Hoog | onbekend |");
  assert.equal(rij(pagina, "| V2 |"), "| V2 | onbekend |");
});

test("niet-geverifieerd telt nooit mee als voldoet; de samenvatting telt per status plus het totaal", () => {
  const { pagina, aantallen } = renderRapport(
    data([
      eis({ id: "8.2.2", hoofdstuk: "V8", status: "niet-geverifieerd", bewijs: undefined }),
      eis({ id: "2.4.1", hoofdstuk: "V2", niveau: 2, status: "voldoet-niet", issue: 795, ernst: "hoog" }),
      eis(),
    ]),
    { 795: "OPEN" },
    LEEG_BORD,
  );
  const verwacht = {
    "| Voldoet |": "| Voldoet | 1 |",
    "| Voldoet gedeeltelijk |": "| Voldoet gedeeltelijk | 0 |",
    "| Voldoet niet |": "| Voldoet niet | 1 |",
    "| Niet van toepassing |": "| Niet van toepassing | 0 |",
    "| Niet geverifieerd |": "| Niet geverifieerd | 1 |",
    "| Te herbeoordelen |": "| Te herbeoordelen | 0 |",
    "| **Totaal** | **3** |": "| **Totaal** | **3** |",
  };
  for (const [begin, verwachteRij] of Object.entries(verwacht)) assert.equal(rij(pagina, begin), verwachteRij);
  assert.equal(aantallen.perErnst.hoog, 1);
  assert.deepEqual(aantallen.perHoofdstuk, { V2: 1, V3: 0, V8: 0 });
});

test("een draft item met een onbekende ernst of hoofdstuk telt als onbekend", () => {
  const bord = { gelezen: true, draftItems: [{ ernst: "onbekend", hoofdstuk: "onbekend" }] };
  const { pagina, aantallen } = renderRapport(data([eis()]), {}, bord);
  assert.equal(aantallen.perErnst.onbekend, 1);
  assert.equal(aantallen.perHoofdstuk.onbekend, 1);
  assert.equal(rij(pagina, "| Onbekend | 1 |"), "| Onbekend | 1 |");
});

test("een eis met een open issue en status voldoet telt als open punt; het bewijs blijft zichtbaar", () => {
  const { pagina, aantallen } = renderRapport(
    data([eis({ issue: 796, ernst: "midden" })]),
    { 796: "OPEN" },
    LEEG_BORD,
  );
  assert.equal(aantallen.perErnst.midden, 1);
  assert.equal(aantallen.perHoofdstuk.V3, 1);
  assert.ok(pagina.includes("| 3.3.1 | L1 | Voldoet | BEWIJS 3.3.1 | - |"));
  assert.ok(!pagina.includes(issueLink(796)), "een open issue staat niet onder Opgeloste punten");
});

test("een gesloten issue laat niet-van-toepassing en te-herbeoordelen ongemoeid", () => {
  const { pagina, aantallen } = renderRapport(
    data([
      eis({ id: "6.3.3", hoofdstuk: "V6", status: "niet-van-toepassing", bewijs: undefined, afwijking: "ADR 0022", issue: 800, ernst: "laag" }),
      eis({ id: "2.4.1", hoofdstuk: "V2", status: "te-herbeoordelen", issue: 801, ernst: "hoog" }),
    ]),
    { 800: "CLOSED", 801: "CLOSED" },
    GEEN_BORD,
  );
  assert.equal(rij(pagina, "| 6.3.3"), "| 6.3.3 | L1 | Niet van toepassing | - | ADR 0022 |");
  assert.equal(rij(pagina, "| 2.4.1"), "| 2.4.1 | L1 | Te herbeoordelen | - | - |");
  assert.equal(rij(pagina, "| Niet van toepassing |"), "| Niet van toepassing | 1 |");
  assert.equal(rij(pagina, "| Te herbeoordelen |"), "| Te herbeoordelen | 1 |");
  assert.equal(aantallen.teHerbeoordelen, 1);
});

test("een issuenummer dat ontbreekt in issueStatus valt stil terug op open (huidig gedrag, voorzichtig)", () => {
  const { pagina, aantallen } = renderRapport(
    data([eis({ id: "2.4.1", hoofdstuk: "V2", status: "voldoet-niet", issue: 795, ernst: "hoog" }), eis({ issue: 796, ernst: "midden" })]),
    {},
    LEEG_BORD,
  );
  assert.equal(aantallen.perErnst.hoog, 1);
  assert.equal(aantallen.perErnst.midden, 1);
  assert.equal(rij(pagina, "| 2.4.1"), "| 2.4.1 | L1 | Voldoet niet | - | - |");
  assert.ok(!pagina.includes(issueLink(796)), "een voldane eis zonder bekende issuestatus is geen opgelost punt");
});

test("een draft item met een geldige ernst en onbekend hoofdstuk, of met een onbekende ernst, wordt geweigerd zonder de waarde te noemen", () => {
  const draai = (draftItem) => renderRapport(data([eis()]), {}, { gelezen: true, draftItems: [draftItem] });
  assert.throws(
    () => draai({ ernst: "hoog", hoofdstuk: "GEHEIM-HOOFDSTUK" }),
    (fout) => /hoofdstuk/.test(fout.message) && !fout.message.includes("GEHEIM"),
  );
  assert.throws(
    () => draai({ ernst: "GEHEIM-ERNST", hoofdstuk: "V3" }),
    (fout) => /ernst/.test(fout.message) && !fout.message.includes("GEHEIM"),
  );
});

test("een lege eisenlijst rendert zonder fout met totaal 0", () => {
  const { pagina, aantallen } = renderRapport(data([]), {}, LEEG_BORD);
  assert.equal(rij(pagina, "| **Totaal** | **0** |"), "| **Totaal** | **0** |");
  assert.equal(aantallen.teHerbeoordelen, 0);
  assert.deepEqual(aantallen.perErnst, { kritiek: 0, hoog: 0, midden: 0, laag: 0 });
  assert.deepEqual(aantallen.perHoofdstuk, {});
});

test("een |-teken in een eis-id wordt in de tabel ge-escaped", () => {
  const { pagina } = renderRapport(
    data([eis({ id: "3.3|1", issue: 796, ernst: "midden" })]),
    { 796: "CLOSED" },
    GEEN_BORD,
  );
  assert.equal(rij(pagina, "| 3.3\\|1 | L1"), "| 3.3\\|1 | L1 | Voldoet | BEWIJS 3.3.1 | - |");
  assert.equal(rij(pagina, "| 3.3\\|1 | 2026"), `| 3.3\\|1 | 2026-12-03 | ${issueLink(796)} |`);
});

test("het aantallenbestand bevat alleen de stand en aantallen", () => {
  const { aantallen } = renderRapport(
    data([eis({ id: "2.4.1", hoofdstuk: "V2", niveau: 2, status: "voldoet-niet", issue: 795, ernst: "hoog", bewijs: "BEWIJS" })]),
    { 795: "OPEN" },
    GEEN_BORD,
  );
  assert.deepEqual(Object.keys(aantallen).sort(), ["bordGelezen", "commit", "datum", "perErnst", "perHoofdstuk", "teHerbeoordelen"]);
  assert.equal(aantallen.commit, "d1b4bac26");
  assert.equal(aantallen.datum, "2026-12-03");
  assert.ok(!JSON.stringify(aantallen).includes("BEWIJS"));
  assert.deepEqual(Object.keys(aantallen.perErnst).sort(), [...ERNSTEN].sort());
});

test("het databestand is gevormd zoals afgesproken; een onbekende waarde is een fout", () => {
  const draai = (eisen) => renderRapport(data(eisen), {}, GEEN_BORD);
  assert.throws(() => draai([eis({ status: "ok" })]), /onbekende status "ok"/i);
  assert.throws(() => draai([eis({ hoofdstuk: "10" })]), /hoofdstuk "10"/i);
  assert.throws(() => draai([eis({ niveau: 4 })]), /niveau 4/i);
  assert.throws(() => draai([eis({ toetsdatum: "3-12-2026" })]), /toetsdatum "3-12-2026"/i);
  assert.throws(() => draai([eis({ status: "voldoet-niet", issue: 795 })]), /ernst/i);
  assert.throws(() => draai([eis({ issue: "795", ernst: "hoog" })]), /issue "795"/i);
  assert.throws(() => renderRapport({ stand: { tag: "main", commit: "d1b4bac26", datum: "gisteren" }, eisen: [] }, {}, GEEN_BORD), /datum "gisteren"/i);
  assert.deepEqual(STATUSSEN, ["voldoet", "gedeeltelijk", "voldoet-niet", "niet-van-toepassing", "niet-geverifieerd", "te-herbeoordelen"]);
});

/** Een nep-gh: legt elke aanroep vast en beantwoordt issue- en projectvragen uit vaste gegevens. */
function nepGh({ issues = {}, items = [], totalCount } = {}) {
  const aanroepen = [];
  return {
    aanroepen,
    gh(args) {
      aanroepen.push(args);
      const [command, sub] = args;
      if (command === "issue" && sub === "view") {
        const nummer = Number(args[2]);
        if (!Object.hasOwn(issues, nummer)) throw new Error(`issue ${nummer} niet gevonden`);
        return JSON.stringify({ state: issues[nummer] });
      }
      if (command === "project" && sub === "item-list") {
        return JSON.stringify({ items, totalCount: totalCount ?? items.length });
      }
      throw new Error(`onverwachte gh-aanroep: ${args.join(" ")}`);
    },
  };
}

/** Een nep-bestandssysteem: `lees` geeft null voor een bestand dat niet bestaat. */
function nepBestanden(inhoud = {}) {
  const geschreven = [];
  return {
    geschreven,
    inhoud,
    lees: (pad) => (Object.hasOwn(inhoud, pad) ? inhoud[pad] : null),
    schrijfBestand: (pad, tekst) => {
      geschreven.push([pad, tekst]);
      inhoud[pad] = tekst;
    },
  };
}

/** Een draft item zoals `gh project item-list` het geeft: zonder `content`, met veldwaarden onder de kleine veldnaam. */
function draftItem(titel, ernst, hoofdstuk) {
  return { id: "PVTI_draft", title: titel, status: "Todo", ernst, hoofdstuk, content: null };
}

/** Een issue-item zoals `gh project item-list` het geeft. */
function issueItem(nummer, ernst, hoofdstuk) {
  return {
    id: `PVTI_${nummer}`,
    title: `GEHEIM-TITEL-${nummer}`,
    status: "Todo",
    ernst,
    hoofdstuk,
    content: { number: nummer, type: "Issue", url: `https://github.com/pinkroccade/nl-portal/issues/${nummer}` },
  };
}

const DATABESTAND_INHOUD = JSON.stringify(
  data([
    eis({ id: "2.4.1", hoofdstuk: "V2", niveau: 2, status: "voldoet-niet", issue: 795, ernst: "hoog", bewijs: "BEWIJS 2.4.1" }),
    eis({ id: "14.2.4", hoofdstuk: "V14", niveau: 2, issue: 796, ernst: "midden" }),
  ]),
);

function draai({ gh: nep, bestanden, bord = null, schrijf = false }) {
  const regels = [];
  asvsRapportBijwerken({ root: ROOT, gh: nep.gh, lees: bestanden.lees, schrijver: bestanden.schrijfBestand, bord, schrijf, log: (r) => regels.push(r) });
  return { aanroepen: nep.aanroepen, regels, geschreven: bestanden.geschreven };
}

test("cli: zonder --schrijf is het een dry-run: meldt wat zou wijzigen, schrijft niets", () => {
  const bestanden = nepBestanden({ [DATABESTAND]: DATABESTAND_INHOUD });
  const { regels, geschreven, aanroepen } = draai({ gh: nepGh({ issues: { 795: "OPEN", 796: "CLOSED" } }), bestanden });
  assert.equal(geschreven.length, 0);
  assert.match(regels.at(-1), /dry-run/i);
  assert.ok(regels.some((r) => r.includes("site/compliance/asvs-5-verificatierapport-bff.md") && /nieuw/.test(r)));
  assert.ok(regels.some((r) => r.includes("docs/asvs-bff-aantallen.json") && /nieuw/.test(r)));
  assert.ok(aanroepen.some((a) => a.join(" ") === "issue view 795 --json state"));
  assert.ok(aanroepen.some((a) => a.join(" ") === "issue view 796 --json state"));
  assert.ok(!aanroepen.some((a) => a[0] === "project"), "zonder --bord wordt het bord niet gelezen");
});

test("cli: met --schrijf schrijft het de pagina en het aantallenbestand", () => {
  const bestanden = nepBestanden({ [DATABESTAND]: DATABESTAND_INHOUD });
  const { geschreven } = draai({ gh: nepGh({ issues: { 795: "OPEN", 796: "CLOSED" } }), bestanden, schrijf: true });
  assert.deepEqual(
    geschreven.map(([pad]) => pad),
    [PAGINA, AANTALLEN],
  );
  const verwacht = renderRapport(JSON.parse(DATABESTAND_INHOUD), { 795: "OPEN", 796: "CLOSED" }, GEEN_BORD);
  assert.equal(geschreven[0][1], verwacht.pagina);
  assert.deepEqual(JSON.parse(geschreven[1][1]), verwacht.aantallen);
});

test("cli: de droge run meldt een ongewijzigd bestand en het verschil, zonder te schrijven", () => {
  const nep = nepGh({ issues: { 795: "OPEN", 796: "CLOSED" } });
  const verwacht = renderRapport(JSON.parse(DATABESTAND_INHOUD), { 795: "OPEN", 796: "CLOSED" }, GEEN_BORD);
  const bestanden = nepBestanden({
    [DATABESTAND]: DATABESTAND_INHOUD,
    [PAGINA]: "oude pagina",
    [AANTALLEN]: `${JSON.stringify(verwacht.aantallen, null, 2)}\r\n`,
  });
  const { regels, geschreven } = draai({ gh: nep, bestanden });
  assert.equal(geschreven.length, 0);
  assert.ok(regels.some((r) => r.includes("asvs-5-verificatierapport-bff.md") && /wijzigen/.test(r)));
  assert.ok(regels.some((r) => r.includes("asvs-bff-aantallen.json") && /ongewijzigd/.test(r)));
});

test("cli: met --bord haalt het de items van het project op met de afgesproken aanroep", () => {
  const bestanden = nepBestanden({ [DATABESTAND]: DATABESTAND_INHOUD });
  const { aanroepen, geschreven } = draai({
    gh: nepGh({ issues: { 795: "OPEN", 796: "CLOSED" }, items: [draftItem("GEHEIM-TITEL", "Laag", "V16")] }),
    bestanden,
    bord: 12,
    schrijf: true,
  });
  assert.ok(
    aanroepen.some((a) =>
      ["project", "item-list", "12", "--owner", "pinkroccade", "--format", "json", "--limit", "1000"].every((v, i) => a[i] === v),
    ),
  );
  const aantallen = JSON.parse(geschreven[1][1]);
  assert.equal(aantallen.bordGelezen, true);
  assert.equal(aantallen.perErnst.laag, 1);
  assert.equal(aantallen.perHoofdstuk.V16, 1);
});

test("cli: draft items tellen, items die een issue zijn niet; geen titel van het bord komt in de uitvoer", () => {
  const bestanden = nepBestanden({ [DATABESTAND]: DATABESTAND_INHOUD });
  const { geschreven, regels } = draai({
    gh: nepGh({
      issues: { 795: "OPEN", 796: "CLOSED" },
      items: [
        draftItem("GEHEIM-TITEL-DRAFT", "Kritiek", "V3"),
        // Het issue van de eis 2.4.1 staat ook op het bord: telt niet opnieuw.
        issueItem(795, "Hoog", "V2"),
        issueItem(999, "Hoog", "V4"),
      ],
    }),
    bestanden,
    bord: 12,
    schrijf: true,
  });
  const [pagina, aantallen] = geschreven.map(([, tekst]) => tekst);
  assert.equal(JSON.parse(aantallen).perErnst.hoog, 1);
  assert.equal(JSON.parse(aantallen).perErnst.kritiek, 1);
  assert.equal(JSON.parse(aantallen).perHoofdstuk.V3, 1);
  assert.ok(!pagina.includes("GEHEIM"), "geen titel op de pagina");
  assert.ok(!aantallen.includes("GEHEIM"), "geen titel in het aantallenbestand");
  assert.ok(!regels.join("\n").includes("GEHEIM"), "geen titel in de meldingen");
  assert.ok(regels.some((r) => /2 item\(s\) met een issue/.test(r)), "meldt hoeveel issue-items het niet zelf telt");
});

test("cli: een issue-item op het bord zonder nummer in content gebruikt de url", () => {
  const bestanden = nepBestanden({ [DATABESTAND]: DATABESTAND_INHOUD });
  const { geschreven } = draai({
    gh: nepGh({
      issues: { 795: "OPEN", 796: "CLOSED" },
      items: [{ id: "PVTI_1", title: "GEHEIM", ernst: "Hoog", hoofdstuk: "V2", content: { url: "https://github.com/pinkroccade/nl-portal/issues/795" } }],
    }),
    bestanden,
    bord: 12,
    schrijf: true,
  });
  assert.equal(JSON.parse(geschreven[1][1]).perErnst.hoog, 1);
});

test("cli: meer items in het project dan opgehaald is een fout, zonder te schrijven", () => {
  const bestanden = nepBestanden({ [DATABESTAND]: DATABESTAND_INHOUD });
  assert.throws(
    () => draai({ gh: nepGh({ issues: { 795: "OPEN", 796: "CLOSED" }, items: [draftItem("GEHEIM", "Laag", "V3")], totalCount: 1001 }), bestanden, bord: 12, schrijf: true }),
    /1001 items.*1 opgehaald/,
  );
  assert.equal(bestanden.geschreven.length, 0);
});

test("cli: een bord-uitvoer die geen JSON is geeft een neutrale fout zonder die uitvoer, zonder te schrijven", () => {
  const bestanden = nepBestanden({ [DATABESTAND]: DATABESTAND_INHOUD });
  const nep = nepGh({ issues: { 795: "OPEN", 796: "CLOSED" } });
  const gh = (args) => (args[0] === "project" ? "GEHEIM-TITEL {niet json" : nep.gh(args));
  assert.throws(
    () => draai({ gh: { gh, aanroepen: nep.aanroepen }, bestanden, bord: 12, schrijf: true }),
    (fout) => fout.message === "Uitvoer van gh project item-list is geen geldige JSON" && !fout.message.includes("GEHEIM"),
  );
  assert.equal(bestanden.geschreven.length, 0);
});

test("cli: een issuestatus die niet opgehaald kan worden is een fout, zonder te schrijven", () => {
  const bestanden = nepBestanden({ [DATABESTAND]: DATABESTAND_INHOUD });
  assert.throws(() => draai({ gh: nepGh({ issues: { 796: "CLOSED" } }), bestanden, schrijf: true }), /issue 795/);
  assert.equal(bestanden.geschreven.length, 0);
  assert.throws(() => draai({ gh: nepGh({ issues: { 795: "open", 796: "CLOSED" } }), bestanden, schrijf: true }), /issue 795/);
  assert.equal(bestanden.geschreven.length, 0);
});

test("cli: een ontbrekend databestand is een fout met de bestandsnaam", () => {
  const bestanden = nepBestanden({});
  assert.throws(() => draai({ gh: nepGh({}), bestanden }), /docs\/asvs-bff\.json/);
});

test("cli: zonder eigen root en lees gebruikt het de repo zelf; het databestand ligt op docs/asvs-bff.json", () => {
  // Alleen gh is vervangen: de standaard root en lezer lezen het echte databestand, dat een issue noemt.
  assert.throws(() => asvsRapportBijwerken({ gh: nepGh().gh, log: () => {} }), /issue \d+.*niet gevonden/);
});
