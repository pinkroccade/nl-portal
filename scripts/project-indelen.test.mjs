import { test } from "node:test";
import assert from "node:assert/strict";
import { projectIndelen } from "./project-indelen.mjs";

const REPO = "pinkroccade/nl-portal";

/**
 * Een project-item in de vorm van `gh project item-list --format json`: het bovenste `repository` is een URL,
 * de issue staat onder `content` (met `repository` als `owner/name`) en bestaande veldwaarden staan als
 * kleine letters op het item zelf (`thema`, `onderdeel`, `fase`, `risico`).
 */
function item(number, titel, over = {}) {
  const { content = {}, ...rest } = over;
  return {
    id: `PVTI_${number}`,
    title: titel,
    status: "Todo",
    labels: [],
    repository: `https://github.com/${REPO}`,
    content: {
      number,
      repository: REPO,
      title: titel,
      type: "Issue",
      url: `https://github.com/${REPO}/issues/${number}`,
      ...content,
    },
    ...rest,
  };
}

function issue(over = {}) {
  const { parent = null, labels = [], ...rest } = over;
  return {
    state: "OPEN",
    labels: { nodes: labels.map((name) => ({ name })) },
    parent: parent === null ? null : { number: parent },
    ...rest,
  };
}

const FIELDS = [
  { id: "F_THema", name: "Thema", options: [{ id: "O_devops", name: "Devops" }] },
  {
    id: "F_Onderdeel",
    name: "Onderdeel",
    options: [{ id: "O_tooling", name: "Devops · tooling en agents" }],
  },
  { id: "F_Fase", name: "Fase", options: [{ id: "O_10", name: "1.0" }] },
  { id: "F_Risico", name: "Risico", options: [{ id: "O_hoog", name: "hoog" }] },
];

/** Een nep-gh: legt elke aanroep vast en beantwoordt ze uit vaste gegevens; gh zelf wordt nooit aangeroepen. */
function nepGh({ items, issues, fields = FIELDS, totalCount = items.length, faalOp = null }) {
  const aanroepen = [];
  return {
    aanroepen,
    gh(args) {
      aanroepen.push(args);
      const [command, sub] = args;
      if (command === "project" && sub === "view") {
        return JSON.stringify({ items: { totalCount } });
      }
      if (command === "project" && sub === "item-list") {
        return JSON.stringify({ items, totalCount: items.length });
      }
      if (command === "project" && sub === "field-list") {
        return JSON.stringify({ fields });
      }
      if (command === "project" && sub === "item-edit") {
        if (faalOp !== null && faalOp(args)) throw new Error("item-edit mislukt");
        return "{}";
      }
      if (command === "api" && sub === "graphql") {
        const query = args.find((a) => a.startsWith("query="));
        if (query.includes("projectV2")) {
          return JSON.stringify({ data: { organization: { projectV2: { id: "PN_5" } } } });
        }
        const number = Number(args.find((a) => a.startsWith("nummer=")).slice("nummer=".length));
        return JSON.stringify({ data: { repository: { issue: issues[number] ?? null } } });
      }
      throw new Error(`onverwachte gh-aanroep: ${args.join(" ")}`);
    },
  };
}

function draai(gegevens, opties = {}) {
  const nep = nepGh(gegevens);
  const regels = [];
  projectIndelen({ gh: nep.gh, log: (regel) => regels.push(regel), ...opties });
  return { aanroepen: nep.aanroepen, regels, schrijfaanroepen: nep.aanroepen.filter((a) => a[1] === "item-edit") };
}

const VOL_ITEM = item(1, "chore(project): mise-taak");
const VOL_ISSUE = issue({ labels: ["severity:high", "blokkeert-1.0"] });

test("cli: zonder --schrijf is het een dry-run: regels tonen, geen schrijfaanroepen", () => {
  const { regels, schrijfaanroepen } = draai({ items: [VOL_ITEM], issues: { 1: VOL_ISSUE } });
  assert.equal(schrijfaanroepen.length, 0);
  assert.equal(regels[0], "pinkroccade/nl-portal#1 chore(project): mise-taak -> - / - / 1.0 / hoog");
  assert.match(regels.at(-1), /dry-run/i);
});

test("cli: met --schrijf zet het de berekende velden met item-edit, alleen de velden met een waarde", () => {
  const { schrijfaanroepen } = draai({ items: [VOL_ITEM], issues: { 1: VOL_ISSUE } }, { schrijf: true });
  assert.deepEqual(
    schrijfaanroepen.map((a) => [a[a.indexOf("--field-id") + 1], a[a.indexOf("--single-select-option-id") + 1]]),
    [
      ["F_Fase", "O_10"],
      ["F_Risico", "O_hoog"],
    ],
  );
  for (const aanroep of schrijfaanroepen) {
    assert.deepEqual(aanroep.slice(0, 3), ["project", "item-edit", "--id"]);
    assert.ok(aanroep.includes("PVTI_1"));
    assert.ok(aanroep.includes("PN_5"));
  }
});

test("cli: met --schrijf worden voor een item met alle vier waarden vier item-edit-aanroepen gedaan", () => {
  const { schrijfaanroepen } = draai(
    {
      items: [item(1, "perf: zaakdetail")],
      issues: { 1: issue({ labels: ["severity:high", "blokkeert-1.0"] }) },
      fields: [
        { id: "F_Thema", name: "Thema", options: [{ id: "O_core", name: "Core" }] },
        { id: "F_Onderdeel", name: "Onderdeel", options: [{ id: "O_perf", name: "Core · performance" }] },
        { id: "F_Fase", name: "Fase", options: [{ id: "O_10", name: "1.0" }] },
        { id: "F_Risico", name: "Risico", options: [{ id: "O_hoog", name: "hoog" }] },
      ],
    },
    { schrijf: true },
  );
  assert.equal(schrijfaanroepen.length, 4);
  assert.deepEqual(
    schrijfaanroepen.map((a) => a[a.indexOf("--single-select-option-id") + 1]).sort(),
    ["O_10", "O_core", "O_hoog", "O_perf"],
  );
});

test("cli: een item met Thema wordt nooit gewijzigd, ook niet met --schrijf", () => {
  const metThema = item(1, "perf: zaakdetail", { thema: "Functies" });
  const { schrijfaanroepen, regels } = draai(
    { items: [metThema], issues: { 1: issue({ labels: ["severity:high"] }) } },
    { schrijf: true },
  );
  assert.equal(schrijfaanroepen.length, 0);
  assert.match(regels[0], /overgeslagen.*thema/i);
});

test("cli: een gesloten issue wordt overgeslagen, ook met --schrijf", () => {
  const { schrijfaanroepen, regels } = draai(
    { items: [VOL_ITEM], issues: { 1: issue({ state: "CLOSED", labels: ["severity:high"] }) } },
    { schrijf: true },
  );
  assert.equal(schrijfaanroepen.length, 0);
  assert.match(regels[0], /overgeslagen.*gesloten/i);
});

const FASE_MET_ANDERE_OPTIE = { id: "F_Fase", name: "Fase", options: [{ id: "O_20", name: "2.0" }] };

test("cli: een onbekende optienaam is een fout met de naam erin en schrijft niets", () => {
  const nep = nepGh({
    items: [VOL_ITEM],
    issues: { 1: VOL_ISSUE },
    fields: FIELDS.map((f) => (f.name === "Fase" ? FASE_MET_ANDERE_OPTIE : f)),
  });
  assert.throws(
    () => projectIndelen({ gh: nep.gh, schrijf: true, log: () => {} }),
    (e) => {
      assert.match(e.message, /onbekende optie "1\.0"/i);
      assert.ok(e.message.includes("Fase"));
      return true;
    },
  );
  assert.equal(nep.aanroepen.filter((a) => a[1] === "item-edit").length, 0);
});

test("cli: een onbekende veldnaam is ook een fout met de naam erin", () => {
  const nep = nepGh({
    items: [VOL_ITEM],
    issues: { 1: VOL_ISSUE },
    fields: FIELDS.filter((f) => f.name !== "Fase"),
  });
  assert.throws(
    () => projectIndelen({ gh: nep.gh, schrijf: true, log: () => {} }),
    (e) => /onbekende veld "Fase"/i.test(e.message),
  );
  assert.equal(nep.aanroepen.filter((a) => a[1] === "item-edit").length, 0);
});

test("cli: een onbekende optie meldt het ook in de dry-run", () => {
  const nep = nepGh({
    items: [VOL_ITEM],
    issues: { 1: VOL_ISSUE },
    fields: FIELDS.map((f) => (f.name === "Fase" ? FASE_MET_ANDERE_OPTIE : f)),
  });
  assert.throws(() => projectIndelen({ gh: nep.gh, log: () => {} }), /onbekende optie "1\.0"/i);
});

test("cli: een kind erft onderdeel en fase van het ouder-item uit dezelfde lijst", () => {
  const { regels, schrijfaanroepen } = draai(
    {
      items: [
        item(10, "perf: Open Zaak migratie", {}),
        item(11, "chore: dependency bump"),
        item(12, "chore: ouder staat niet in de lijst"),
      ],
      issues: {
        10: issue({ labels: ["blokkeert-1.0"] }),
        11: issue({ parent: 10 }),
        12: issue({ parent: 99 }),
      },
      fields: [
        { id: "F_Onderdeel", name: "Onderdeel", options: [{ id: "O_perf", name: "Core · performance" }] },
        { id: "F_Thema", name: "Thema", options: [{ id: "O_core", name: "Core" }] },
        { id: "F_Fase", name: "Fase", options: [{ id: "O_10", name: "1.0" }] },
      ],
    },
    { schrijf: true },
  );
  assert.equal(regels[0], "pinkroccade/nl-portal#10 perf: Open Zaak migratie -> Core / Core · performance / 1.0 / -");
  assert.equal(regels[1], "pinkroccade/nl-portal#11 chore: dependency bump -> Core / Core · performance / 1.0 / -");
  assert.equal(regels[2], "pinkroccade/nl-portal#12 chore: ouder staat niet in de lijst -> - / - / - / -");
  assert.equal(schrijfaanroepen.length, 6);
});

test("cli: de item- en veldlijst komen van project 5 van pinkroccade", () => {
  const { aanroepen } = draai({ items: [VOL_ITEM], issues: { 1: VOL_ISSUE } });
  assert.ok(
    aanroepen.some((a) =>
      ["project", "item-list", "5", "--owner", "pinkroccade", "--format", "json", "-L", "1000"].every((v, i) => a[i] === v),
    ),
  );
  assert.ok(
    aanroepen.some((a) =>
      ["project", "field-list", "5", "--owner", "pinkroccade", "--format", "json"].every((v, i) => a[i] === v),
    ),
  );
  const graphql = aanroepen.find((a) => a[0] === "api" && a[1] === "graphql");
  assert.match(graphql.find((a) => a.startsWith("query=")), /parent \{\s*number\s*\}/);
});

const VIER_VELDEN = [
  { id: "F_Thema", name: "Thema", options: [{ id: "O_core", name: "Core" }] },
  { id: "F_Onderdeel", name: "Onderdeel", options: [{ id: "O_perf", name: "Core · performance" }] },
  { id: "F_Fase", name: "Fase", options: [{ id: "O_10", name: "1.0" }] },
  { id: "F_Risico", name: "Risico", options: [{ id: "O_hoog", name: "hoog" }, { id: "O_laag", name: "laag" }] },
];

const veldId = (a) => a[a.indexOf("--field-id") + 1];

test("cli: per item gaat Thema als laatste veld", () => {
  const { schrijfaanroepen } = draai(
    {
      items: [item(1, "perf: zaakdetail")],
      issues: { 1: issue({ labels: ["severity:high", "blokkeert-1.0"] }) },
      fields: VIER_VELDEN,
    },
    { schrijf: true },
  );
  assert.equal(veldId(schrijfaanroepen.at(-1)), "F_Thema");
  assert.equal(schrijfaanroepen.length, 4);
});

test("cli: een falende item-edit halverwege laat Thema ongezet, zodat het item opnieuw ingedeeld kan worden", () => {
  const nep = nepGh({
    items: [item(1, "perf: zaakdetail")],
    issues: { 1: issue({ labels: ["severity:high", "blokkeert-1.0"] }) },
    fields: VIER_VELDEN,
    faalOp: (args) => veldId(args) === "F_Risico",
  });
  assert.throws(() => projectIndelen({ gh: nep.gh, schrijf: true, log: () => {} }), /item-edit mislukt/);
  const geschreven = nep.aanroepen.filter((a) => a[1] === "item-edit").map(veldId);
  assert.ok(!geschreven.includes("F_Thema"));
  assert.deepEqual(geschreven, ["F_Onderdeel", "F_Fase", "F_Risico"]);
});

test("cli: een bestaand veld wordt niet overschreven: handmatig Risico laag blijft bij label severity:high", () => {
  const { schrijfaanroepen, regels } = draai(
    {
      items: [item(1, "perf: zaakdetail", { risico: "laag" })],
      issues: { 1: issue({ labels: ["severity:high", "blokkeert-1.0"] }) },
      fields: VIER_VELDEN,
    },
    { schrijf: true },
  );
  assert.ok(!schrijfaanroepen.some((a) => veldId(a) === "F_Risico"));
  assert.deepEqual(schrijfaanroepen.map(veldId), ["F_Onderdeel", "F_Fase", "F_Thema"]);
  assert.match(regels[0], /\/ \(laag\)$/);
});

test("cli: Thema volgt een handmatig ingesteld Onderdeel dat niet wordt overschreven", () => {
  const { schrijfaanroepen } = draai(
    {
      items: [item(1, "perf: zaakdetail", { onderdeel: "Core · performance" })],
      issues: { 1: issue() },
      fields: VIER_VELDEN,
    },
    { schrijf: true },
  );
  assert.deepEqual(schrijfaanroepen.map(veldId), ["F_Thema"]);
});

const ERFVELDEN = [
  { id: "F_Thema", name: "Thema", options: [{ id: "O_core", name: "Core" }, { id: "O_doc", name: "Documentatie" }] },
  {
    id: "F_Onderdeel",
    name: "Onderdeel",
    options: [
      { id: "O_pay", name: "Core · payment" },
      { id: "O_perf", name: "Core · performance" },
      { id: "O_docs", name: "Documentatie · docs en i18n" },
    ],
  },
  { id: "F_Fase", name: "Fase", options: [{ id: "O_na", name: "Na 1.0" }, { id: "O_10", name: "1.0" }] },
];

test("cli: een kind erft de werkelijke waarden van het ouder-item, ook een handmatig onderdeel en fase", () => {
  const { regels } = draai({
    items: [
      // de regels op de ouder zouden Core · performance / 1.0 geven; de handmatige waarden winnen
      item(10, "perf: ouder", { onderdeel: "Core · payment", fase: "Na 1.0" }),
      item(11, "chore: kind"),
    ],
    issues: { 10: issue({ labels: ["blokkeert-1.0"] }), 11: issue({ parent: 10 }) },
    fields: ERFVELDEN,
  });
  assert.equal(regels[0], "pinkroccade/nl-portal#10 perf: ouder -> Core / (Core · payment) / (Na 1.0) / -");
  assert.equal(regels[1], "pinkroccade/nl-portal#11 chore: kind -> Core / Core · payment / Na 1.0 / -");
});

test("cli: een leeg veld op het ouder-item valt terug op de regels op de ouder, ook als de titel een andere regel raakt", () => {
  const { regels } = draai({
    items: [
      // geen onderdeel of fase op de ouder: de titel (docs) en het label (blokkeert-1.0) leveren ze
      item(10, "docs: ouder", { risico: "hoog" }),
      item(11, "chore: kind"),
    ],
    issues: { 10: issue({ labels: ["blokkeert-1.0"] }), 11: issue({ parent: 10 }) },
    fields: [...ERFVELDEN, { id: "F_Risico", name: "Risico", options: [{ id: "O_hoog", name: "hoog" }] }],
  });
  assert.equal(regels[0], "pinkroccade/nl-portal#10 docs: ouder -> Documentatie / Documentatie · docs en i18n / 1.0 / (hoog)");
  assert.equal(regels[1], "pinkroccade/nl-portal#11 chore: kind -> Documentatie / Documentatie · docs en i18n / 1.0 / -");
});

test("cli: de ouder moet in dezelfde repository staan: hetzelfde nummer elders telt niet", () => {
  const { regels } = draai({
    items: [
      item(10, "perf: ouder", { content: { repository: "pinkroccade/ander", url: "https://github.com/pinkroccade/ander/issues/10" } }),
      item(11, "chore: kind"),
    ],
    issues: { 10: issue(), 11: issue({ parent: 10 }) },
    fields: ERFVELDEN,
  });
  assert.equal(regels[0], "pinkroccade/ander#10 perf: ouder -> Core / Core · performance / - / -");
  assert.equal(regels[1], "pinkroccade/nl-portal#11 chore: kind -> - / - / - / -");
});

test("cli: het repository-veld op het item is een URL; de repository komt uit content", () => {
  const { aanroepen } = draai({ items: [item(1, "perf: x")], issues: { 1: issue() }, fields: ERFVELDEN });
  const graphql = aanroepen.find((a) => a[0] === "api" && a[1] === "graphql");
  assert.ok(graphql.includes("eigenaar=pinkroccade"));
  assert.ok(graphql.includes("naam=nl-portal"));
});

test("cli: zonder content.repository valt het terug op content.url", () => {
  const zonder = item(1, "perf: x");
  delete zonder.content.repository;
  const { aanroepen } = draai({ items: [zonder], issues: { 1: issue() }, fields: ERFVELDEN });
  const graphql = aanroepen.find((a) => a[0] === "api" && a[1] === "graphql");
  assert.ok(graphql.includes("naam=nl-portal"));
});

test("cli: een pull request als item wordt overgeslagen met een duidelijke regel", () => {
  const pr = item(5, "feat: pr", {
    content: { type: "PullRequest", url: `https://github.com/${REPO}/pull/5` },
  });
  const { regels, aanroepen } = draai({ items: [pr, VOL_ITEM], issues: { 1: VOL_ISSUE } });
  assert.match(regels[0], /#5 feat: pr -> overgeslagen: geen issue \(PullRequest\)/);
  assert.match(regels[1], /#1 /);
  assert.equal(aanroepen.filter((a) => a[0] === "api").length, 1);
});

test("cli: een issue dat niet gevonden wordt laat de run niet crashen", () => {
  const { regels } = draai({ items: [item(7, "feat: weg"), VOL_ITEM], issues: { 1: VOL_ISSUE } });
  assert.match(regels[0], /#7 feat: weg -> overgeslagen: issue niet gevonden/);
  assert.match(regels[1], /#1 /);
});

test("cli: meer items in het project dan opgehaald is een fout, zonder te schrijven", () => {
  const nep = nepGh({ items: [VOL_ITEM], issues: { 1: VOL_ISSUE }, totalCount: 1001 });
  assert.throws(
    () => projectIndelen({ gh: nep.gh, schrijf: true, log: () => {} }),
    /1001 items.*1 opgehaald/,
  );
  assert.equal(nep.aanroepen.filter((a) => a[1] === "item-edit").length, 0);
});

test("cli: de totalCount komt van project view van project 5", () => {
  const { aanroepen } = draai({ items: [VOL_ITEM], issues: { 1: VOL_ISSUE } });
  assert.ok(
    aanroepen.some((a) => ["project", "view", "5", "--owner", "pinkroccade", "--format", "json"].every((v, i) => a[i] === v)),
  );
});
