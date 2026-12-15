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

// Data loader voor modulereferentie.md: leest het gegenereerde modulemodel (`site/public/modules.json`, zie #1212).
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

export interface ModuleRegel {
  module: string;
  flag: string;
  requires: string[];
  allRequired: string[];
  koppelingen: string[];
  moduleConfiguratie: string | null;
}

export interface ModuleModel {
  schemaVersie: number;
  bron: string;
  modules: ModuleRegel[];
}

declare const data: ModuleModel;
export { data };

const BESTAND = join(dirname(fileURLToPath(import.meta.url)), "..", "public", "modules.json");

export default {
  watch: [BESTAND],
  load(): ModuleModel {
    return JSON.parse(readFileSync(BESTAND, "utf8")) as ModuleModel;
  },
};
