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
import type { TestInfo } from "@playwright/test";

// Het cross-tenant-rapport (scenario, verwachting, uitkomst) wordt door support/rapport-reporter.ts uit de annotaties van de
// tests gebouwd. Elke test legt zijn verwachting vooraf vast en noteert wat hij waarnam; de uitkomst (geslaagd of mislukt)
// komt van Playwright zelf. Zo kan het rapport nooit een groene uitkomst melden voor een test die faalde.
export const VERWACHTING = "verwachting";
export const WAARGENOMEN = "waargenomen";

export function verwacht(info: TestInfo, tekst: string): void {
  info.annotations.push({ type: VERWACHTING, description: tekst });
}

export function neemWaar(info: TestInfo, tekst: string): void {
  info.annotations.push({ type: WAARGENOMEN, description: tekst });
}
