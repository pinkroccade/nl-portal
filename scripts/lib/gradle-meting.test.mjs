import { test } from "node:test";
import assert from "node:assert/strict";
import { parseDuur, parseProfileTaken, parseJunitXml, perTaak, perKlasse, renderMarkdown, renderCsv } from "./gradle-meting.mjs";

test("parseDuur leest seconden, minuten en uren van het Gradle-profiel", () => {
  assert.equal(parseDuur("5.939s"), 5.939);
  assert.equal(parseDuur("0s"), 0);
  assert.equal(parseDuur("2m 3.5s"), 123.5);
  assert.equal(parseDuur("1h 1m 1s"), 3661);
  assert.equal(parseDuur("onzin"), null);
});

const profielHtml = `
<div class="tab" id="tab3"><h2>Other</h2></div>
<div class="tab" id="tab4">
<h2>Task Execution</h2>
<table><thead><tr><th>Task</th><th class="numeric">Duration</th><th>Result</th></tr></thead>
<tr><td>:</td><td class="numeric">5.939s</td><td>(total)</td></tr>
<tr><td class="indentPath">:compileKotlin</td><td class="numeric">5.693s</td><td>
</td></tr>
<tr><td>:core</td><td class="numeric">1m 2.5s</td><td>(total)</td></tr>
<tr><td class="indentPath">:core:test</td><td class="numeric">1m 2.0s</td><td>
</td></tr>
<tr><td class="indentPath">:core:compileJava</td><td class="numeric">0.010s</td><td>NO-SOURCE</td></tr>
</table></div>
<div class="tab" id="tab5"><td>:buiten</td><td class="numeric">9s</td></div>`;

test("parseProfileTaken geeft alleen de taken uit het tabblad Task Execution, zonder project-totalen", () => {
  assert.deepEqual(parseProfileTaken(profielHtml), [
    { taak: ":compileKotlin", seconden: 5.693, resultaat: "" },
    { taak: ":core:test", seconden: 62, resultaat: "" },
    { taak: ":core:compileJava", seconden: 0.01, resultaat: "NO-SOURCE" },
  ]);
});

test("parseJunitXml leest klasse, aantal tests en duur, en slaat een ongeldig bestand over", () => {
  const xml = `<?xml version="1.0"?><testsuite name="nl.A" tests="3" skipped="1" failures="0" errors="0" time="12.345"><testcase/></testsuite>`;
  assert.deepEqual(parseJunitXml(xml, "core:test"), { klasse: "nl.A", bron: "core:test", tests: 3, seconden: 12.345 });
  assert.equal(parseJunitXml("<html/>", "x"), null);
});

test("perKlasse sorteert aflopend op duur", () => {
  const rij = (klasse, seconden) => ({ klasse, bron: "b", tests: 1, seconden });
  assert.deepEqual(perKlasse([rij("a", 1), rij("b", 5), rij("c", 3)]).map((r) => r.klasse), ["b", "c", "a"]);
});

test("perTaak sorteert aflopend en laat taken van 0 s weg", () => {
  const taken = [{ taak: ":a", seconden: 0 }, { taak: ":b", seconden: 2 }, { taak: ":c", seconden: 7 }];
  assert.deepEqual(perTaak(taken).map((t) => t.taak), [":c", ":b"]);
});

test("renderMarkdown toont de top-N van taken en klassen met totalen", () => {
  const md = renderMarkdown({
    taken: [{ taak: ":core:test", seconden: 62, resultaat: "" }],
    klassen: [{ klasse: "nl.A", bron: "core:test", tests: 3, seconden: 12.3456 }],
    top: 5,
  });
  assert.match(md, /### Duur per Gradle-taak/);
  assert.match(md, /\| `:core:test` \| 62\.0 \|/);
  assert.match(md, /### Duur per testklasse/);
  assert.match(md, /\| `nl\.A` \| core:test \| 3 \| 12\.35 \|/);
  assert.match(md, /Som testklassen: 12\.3 s/);
});

test("renderCsv schrijft een kop en een rij per klasse", () => {
  const csv = renderCsv([{ klasse: "nl.A", bron: "core:test", tests: 3, seconden: 1.5 }]);
  assert.equal(csv, "klasse,bron,tests,seconden\nnl.A,core:test,3,1.500\n");
});

test("renderCsv sorteert aflopend op duur en muteert de invoer niet", () => {
  const rij = (klasse, seconden) => ({ klasse, bron: "b", tests: 1, seconden });
  const invoer = [rij("a", 1), rij("b", 5)];
  const csv = renderCsv(invoer);
  assert.deepEqual(csv.split("\n").slice(1, 3).map((r) => r.split(",")[0]), ["b", "a"]);
  assert.deepEqual(invoer.map((r) => r.klasse), ["a", "b"]);
});
