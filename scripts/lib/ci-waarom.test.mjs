import { test } from "node:test";
import assert from "node:assert/strict";
import {
  stripLogPrefix,
  firstError,
  failingTests,
  pitestSurvivors,
  uncoveredNewLines,
  collapseRanges,
  parseRunId,
} from "./ci-waarom.mjs";

const gradleLog = [
  "backend\tTest\t2026-12-01T10:00:00.0000000Z > Task :core:test",
  "backend\tTest\t2026-12-01T10:00:01.0000000Z ",
  "backend\tTest\t2026-12-01T10:00:02.0000000Z TenantServiceTest > laadt tenant FAILED",
  "backend\tTest\t2026-12-01T10:00:03.0000000Z     org.opentest4j.AssertionFailedError at TenantServiceTest.kt:42",
  "backend\tTest\t2026-12-01T10:00:04.0000000Z         Caused by: java.lang.IllegalStateException: geen tenant",
  "backend\tTest\t2026-12-01T10:00:05.0000000Z         at nl.nlportal.Foo.bar(Foo.kt:3)",
  "backend\tTest\t2026-12-01T10:00:06.0000000Z OtherTest > ok PASSED",
  "backend\tTest\t2026-12-01T10:00:07.0000000Z OtherTest > kapot() FAILED",
  "backend\tTest\t2026-12-01T10:00:08.0000000Z     java.lang.NullPointerException at OtherTest.kt:9",
  "backend\tTest\t2026-12-01T10:00:09.0000000Z * What went wrong:",
  "backend\tTest\t2026-12-01T10:00:10.0000000Z Execution failed for task ':core:test'.",
].join("\n");

test("stripLogPrefix haalt job, stap en tijdstempel van gh-loglijnen", () => {
  assert.equal(stripLogPrefix("job\tstap\t2026-12-01T10:00:00.1Z hallo"), "hallo");
  assert.equal(stripLogPrefix("zonder prefix"), "zonder prefix");
});

test("firstError geeft de eerste ##[error]-regel", () => {
  const log =
    "a\tb\t2026-12-01T10:00:00Z gewoon\na\tb\t2026-12-01T10:00:01Z ##[error]Process completed with exit code 1.";
  assert.equal(firstError(log), "Process completed with exit code 1.");
});

test("firstError valt terug op de regel na 'What went wrong'", () => {
  assert.equal(firstError(gradleLog), "Execution failed for task ':core:test'.");
});

test("firstError valt terug op de eerste regel met error", () => {
  assert.equal(firstError("x\nTS2322: Type error in a.ts\ny"), "TS2322: Type error in a.ts");
});

test("firstError verkiest de echte fout boven de generieke exitcode-regel en negeert kleurcodes", () => {
  const esc = String.fromCharCode(27);
  const log = [
    `j	s	2026-12-01T10:00:00Z ${esc}[31mmise${esc}[0m ${esc}[31mERROR${esc}[0m failed to resolve syft`,
    "j\ts\t2026-12-01T10:00:01Z ##[error]Process completed with exit code 1.",
  ].join("\n");
  assert.equal(firstError(log), "mise ERROR failed to resolve syft");
});

test("firstError zonder fout geeft null", () => {
  assert.equal(firstError("alles goed"), null);
});

test("failingTests geeft naam plus eerste Caused by, of anders de eerste uitzondering", () => {
  assert.deepEqual(failingTests(gradleLog), [
    { name: "TenantServiceTest > laadt tenant", cause: "java.lang.IllegalStateException: geen tenant" },
    { name: "OtherTest > kapot()", cause: "java.lang.NullPointerException at OtherTest.kt:9" },
  ]);
});

test("failingTests herkent vitest-fouten", () => {
  const log = [
    " FAIL  src/a.test.ts > component > toont titel",
    "AssertionError: expected 'x' to be 'y'",
    "  at src/a.test.ts:5",
  ].join("\n");
  assert.deepEqual(failingTests(log), [
    { name: "src/a.test.ts > component > toont titel", cause: "AssertionError: expected 'x' to be 'y'" },
  ]);
});

const mutationsXml = `<?xml version="1.0"?><mutations>
<mutation detected='true' status='KILLED'><sourceFile>A.kt</sourceFile><mutatedClass>nl.A</mutatedClass><mutatedMethod>m</mutatedMethod><lineNumber>10</lineNumber><mutator>X</mutator><description>a</description></mutation>
<mutation detected='false' status='SURVIVED'><sourceFile>A.kt</sourceFile><mutatedClass>nl.A</mutatedClass><mutatedMethod>m</mutatedMethod><lineNumber>12</lineNumber><mutator>X</mutator><description>negated conditional</description></mutation>
<mutation detected='false' status='NO_COVERAGE'><sourceFile>A.kt</sourceFile><mutatedClass>nl.A</mutatedClass><mutatedMethod>n</mutatedMethod><lineNumber>20</lineNumber><mutator>Y</mutator><description>removed call</description></mutation>
<mutation detected='true' status='KILLED'><sourceFile>B.kt</sourceFile><mutatedClass>nl.B</mutatedClass><mutatedMethod>m</mutatedMethod><lineNumber>1</lineNumber><mutator>X</mutator><description>b</description></mutation>
</mutations>`;

test("pitestSurvivors geeft per klasse score en overlevers met regelnummer, alleen klassen met overlevers", () => {
  assert.deepEqual(pitestSurvivors(mutationsXml), [
    {
      klasse: "nl.A",
      score: 33,
      gedood: 1,
      totaal: 3,
      overlevers: [
        { regel: 12, status: "SURVIVED", beschrijving: "negated conditional" },
        { regel: 20, status: "NO_COVERAGE", beschrijving: "removed call" },
      ],
    },
  ]);
});

test("pitestSurvivors decodeert xml-entiteiten", () => {
  const xml = `<mutation detected='false' status='SURVIVED'><sourceFile>A.kt</sourceFile><mutatedClass>nl.A</mutatedClass><lineNumber>1</lineNumber><description>a &gt;= b &amp;&amp; c</description></mutation>`;
  assert.equal(pitestSurvivors(xml)[0].overlevers[0].beschrijving, "a >= b && c");
});

test("collapseRanges voegt opeenvolgende regels samen", () => {
  assert.equal(collapseRanges([3, 1, 2, 7, 9, 10]), "1-3, 7, 9-10");
  assert.equal(collapseRanges([]), "");
});

test("uncoveredNewLines houdt alleen nieuwe regels zonder hits", () => {
  const lines = [
    { line: 1, isNew: true, lineHits: 0 },
    { line: 2, isNew: true, lineHits: 3 },
    { line: 3, isNew: false, lineHits: 0 },
    { line: 4, isNew: true },
    { line: 5, isNew: true, lineHits: 0 },
  ];
  assert.deepEqual(uncoveredNewLines(lines), [1, 5]);
});

test("parseRunId haalt het run-id uit een check-url", () => {
  assert.equal(parseRunId("https://github.com/o/r/actions/runs/123/job/456"), "123");
  assert.equal(parseRunId("https://docs.renovatebot.com/x"), null);
});
