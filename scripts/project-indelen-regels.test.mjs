import { test } from "node:test";
import assert from "node:assert/strict";
import { indeel, ONDERDELEN } from "./project-indelen-regels.mjs";

const EXPECTED_ONDERDELEN = [
  "Core · architectuur",
  "Core · authenticatie",
  "Core · foutafhandeling",
  "Core · frontend",
  "Core · payment",
  "Core · performance",
  "Dev-experience · CI en teststabiliteit",
  "Dev-experience · tooling en agents",
  "Devops · Kubernetes",
  "Devops · configuratie en flags",
  "Devops · gezondheid en alarmen",
  "Devops · metrics, traces en logs",
  "Documentatie · docs en i18n",
  "Documentatie · runbooks en handleidingen",
  "Functies · Communicatie en klantcontact",
  "Functies · MijnAfspraken",
  "Functies · MijnAfval",
  "Functies · MijnBerichten",
  "Functies · MijnTaken",
  "Functies · MijnVergunningen",
  "Functies · Open Zaak",
  "Nog te bepalen",
  "Security",
];

test("ONDERDELEN bevat exact de onderdelen van het project", () => {
  assert.deepEqual([...ONDERDELEN], EXPECTED_ONDERDELEN);
});

const OUDER = { thema: "Core", onderdeel: "Core · payment", fase: "1.0", risico: "hoog" };

const ONDERDEEL_GEVALLEN = [
  ["security: tokenrotatie van de signing key", "Security"],
  ["security(auth): sessie verlengen", "Security"],
  ["feat: payment-direct koppeling", "Core · payment"],
  ["fix(payment): afschriften uit payment-direct", "Core · payment"],
  ["feat: afvalpas tonen", "Functies · MijnAfval"],
  ["fix: Diftar-tarieven afronden", "Functies · MijnAfval"],
  ["docs: walkthrough-frontend bijwerken", "Documentatie · docs en i18n"],
  ["docs(i18n): vertalingen", "Documentatie · docs en i18n"],
  ["perf: zaakdetail cachen", "Core · performance"],
  ["perf(backend): trage query", "Core · performance"],
  ["feat(frontend): tabel sorteren", "Core · frontend"],
  ["fix(frontend): focus na modal", "Core · frontend"],
  ["chore(frontend): dependency bump", "Core · frontend"],
  ["refactor(frontend): tabel splitsen", "Core · frontend"],
  ["test(frontend): flaky test herstellen", "Core · frontend"],
  ["feat: openklant notificaties versturen", "Functies · Communicatie en klantcontact"],
  ["feat(taak): taak toewijzen", "Functies · MijnTaken"],
  ["fix(taak): taak sluiten mislukt", "Functies · MijnTaken"],
];

test("onderdeel: elke regel uit de opdracht heeft een geval", () => {
  for (const [titel, onderdeel] of ONDERDEEL_GEVALLEN) {
    assert.equal(indeel({ titel }).onderdeel, onderdeel, titel);
  }
});

test("onderdeel: de eerste treffer wint", () => {
  assert.equal(indeel({ titel: "security(afval): token van de afvalservice" }).onderdeel, "Security");
  assert.equal(indeel({ titel: "docs: openklant documenteren" }).onderdeel, "Documentatie · docs en i18n");
  assert.equal(indeel({ titel: "feat(frontend): afvalkaart" }).onderdeel, "Functies · MijnAfval");
  assert.equal(indeel({ titel: "perf(taak): taken laden" }).onderdeel, "Core · performance");
});

test("onderdeel: zonder treffer ontbreken onderdeel en thema", () => {
  const w = indeel({ titel: "chore: dependency bijwerken" });
  assert.equal(w.onderdeel, undefined);
  assert.equal(w.thema, undefined);
  assert.equal(w.fase, undefined);
  assert.equal(w.risico, undefined);
});

test("onderdeel: de ouder erft onderdeel en fase door, en het thema volgt uit het onderdeel", () => {
  const w = indeel({ titel: "chore: dependency bijwerken", ouder: OUDER });
  assert.deepEqual(w, { thema: "Core", onderdeel: "Core · payment", fase: "1.0", risico: undefined });
  assert.equal(indeel({ titel: "chore: x", ouder: { ...OUDER, onderdeel: "Nog te bepalen" } }).thema, "Nog te bepalen");
  assert.equal(indeel({ titel: "chore: x", ouder: { ...OUDER, onderdeel: "Security" } }).thema, "Security");
});

test("onderdeel: een eigen regel wint van overerving", () => {
  const w = indeel({ titel: "docs: runbook payment", ouder: OUDER });
  assert.deepEqual(w, { thema: "Documentatie", onderdeel: "Documentatie · docs en i18n", fase: "1.0", risico: undefined });
});

test("fase: blokkeert-1.0 geeft 1.0, zonder dat label geen fase (ouder null)", () => {
  assert.equal(indeel({ titel: "feat: x", labels: ["risico:hoog", "blokkeert-1.0"] }).fase, "1.0");
  assert.equal(indeel({ titel: "feat: x", labels: ["risico:hoog"] }).fase, undefined);
  assert.equal(indeel({ titel: "feat: x" }).fase, undefined);
});

test("risico: severity en risico-labels, eerste treffer wint", () => {
  assert.equal(indeel({ titel: "feat: x", labels: ["severity:critical", "severity:high"] }).risico, "kritiek");
  assert.equal(indeel({ titel: "feat: x", labels: ["severity:high"] }).risico, "hoog");
  assert.equal(indeel({ titel: "feat: x", labels: ["risico:hoog"] }).risico, "hoog");
  assert.equal(indeel({ titel: "feat: x", labels: ["risico:laag"] }).risico, "laag");
  assert.equal(indeel({ titel: "feat: x", labels: ["needs-triage"] }).risico, undefined);
});

test("elke waarde die indeel als onderdeel teruggeeft staat in ONDERDELEN", () => {
  const gevallen = [
    ...ONDERDEEL_GEVALLEN.map(([titel]) => ({ titel })),
    ...ONDERDELEN.map((onderdeel) => ({ titel: "chore: x", ouder: { ...OUDER, onderdeel } })),
    { titel: "security: x", ouder: OUDER },
  ];
  for (const geval of gevallen) {
    const { onderdeel, thema } = indeel(geval);
    assert.ok(ONDERDELEN.includes(onderdeel), `onbekend onderdeel: ${onderdeel}`);
    assert.equal(thema, onderdeel.split(" · ")[0]);
  }
});
