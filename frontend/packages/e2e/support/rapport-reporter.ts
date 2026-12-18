/*
 * Copyright 2026 PinkRoccade Local Government B.V.
 *
 * Licensed under EUPL, Version 1.2 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
import { mkdirSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import type { Reporter, TestCase, TestResult } from "@playwright/test/reporter";
import { VERWACHTING, WAARGENOMEN } from "./rapport";

type Regel = {
  scenario: string;
  omgeving: string;
  verwachting: string;
  waargenomen: string;
  uitkomst: "geslaagd" | "mislukt" | "overgeslagen" | "bekende beperking";
  fout?: string;
};

const UITKOMST: Record<TestResult["status"], Regel["uitkomst"]> = {
  passed: "geslaagd",
  failed: "mislukt",
  timedOut: "mislukt",
  interrupted: "mislukt",
  skipped: "overgeslagen",
};

const cel = (tekst: string) =>
  tekst.replace(/\|/g, "\|").replace(/\r?\n/g, " ");

/**
 * Schrijft het cross-tenant-rapport naar rapport/cross-tenant-rapport.{md,json}: per scenario de verwachting, wat de test
 * waarnam en de uitkomst, per browser (de login draait in Chromium, Firefox en WebKit). Het is een CI-artefact en gaat in de
 * stapsamenvatting; de job faalt zelf op een mislukte test, niet op het rapport.
 */
export default class RapportReporter implements Reporter {
  private readonly regels: Regel[] = [];
  // Naast de config, niet in de testmap: het rapport staat in packages/e2e/rapport (gitignored, CI-artefact).
  private readonly map = join(
    dirname(fileURLToPath(import.meta.url)),
    "..",
    "rapport",
  );

  onTestEnd(test: TestCase, result: TestResult): void {
    // Een herpoging overschrijft de vorige uitkomst van dezelfde test.
    const verwachting =
      test.annotations.find((a) => a.type === VERWACHTING)?.description ?? "";
    const waargenomen =
      result.annotations
        .concat(test.annotations)
        .find((a) => a.type === WAARGENOMEN)?.description ?? "";
    const regel: Regel = {
      scenario: test.titlePath().slice(3).join(" > "),
      omgeving: test.parent.project()?.name ?? "",
      verwachting,
      waargenomen,
      // Een test die als verwachte mislukking is gemarkeerd (test.fail) en ook mislukte, is een bekende beperking en geen groene
      // uitkomst. Slaagt zo'n test onverwacht, dan is dat "mislukt": Playwright laat de run dan ook falen.
      uitkomst:
        test.expectedStatus === "failed"
          ? result.status === "passed"
            ? "mislukt"
            : result.status === "failed" || result.status === "timedOut"
              ? "bekende beperking"
              : UITKOMST[result.status]
          : UITKOMST[result.status],
      fout: result.error?.message?.split("\n")[0],
    };
    const bestaand = this.regels.findIndex(
      (r) =>
        `${r.omgeving}::${r.scenario}` ===
        `${test.parent.project()?.name}::${regel.scenario}`,
    );
    if (bestaand >= 0) this.regels[bestaand] = regel;
    else this.regels.push(regel);
  }

  onEnd(): void {
    mkdirSync(this.map, { recursive: true });
    writeFileSync(
      join(this.map, "cross-tenant-rapport.json"),
      JSON.stringify(this.regels, null, 2),
    );
    const geslaagd = this.regels.filter(
      (r) => r.uitkomst === "geslaagd",
    ).length;
    const kop = [
      "# Cross-tenant-rapport (Playwright, #524 deel 2)",
      "",
      `${geslaagd} van ${this.regels.length} scenario's geslaagd.`,
      "",
      "| Scenario | Omgeving | Verwachting | Waargenomen | Uitkomst |",
      "|---|---|---|---|---|",
    ];
    const rijen = this.regels.map(
      (r) =>
        `| ${cel(r.scenario)} | ${r.omgeving} | ${cel(r.verwachting)} | ${cel(r.waargenomen || r.fout || "")} | ${r.uitkomst} |`,
    );
    writeFileSync(
      join(this.map, "cross-tenant-rapport.md"),
      [...kop, ...rijen, ""].join("\n"),
    );
  }
}
