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
import typescriptParser from "@typescript-eslint/parser";
import typescriptPlugin from "@typescript-eslint/eslint-plugin";
import hooksPlugin from "eslint-plugin-react-hooks";
import { copyrightHeaderConfig } from "./eslint-rules/copyright-header.mjs";

// Lint-staged only (ADR 0015): brings the PinkRoccade end year of committed files up to date.
// The regular eslint.config.mjs accepts any year, so CI does not fail on 1 January.
export default [
  {
    files: ["**/*.{ts,tsx}"],
    languageOptions: { parser: typescriptParser },
    // Geen regel hiervan staat aan; ze zijn alleen geregistreerd zodat een
    // `eslint-disable` voor zo'n regel in een staged bestand oplost. Zonder die
    // registratie faalt de pre-commit met "Definition for rule ... was not found".
    plugins: {
      "@typescript-eslint": typescriptPlugin,
      "react-hooks": hooksPlugin,
    },
    // En omdat die regels hier uitstaan, lijkt elke `eslint-disable` ervoor
    // ongebruikt. Deze pas draait met `--fix` en zou ze anders weggooien.
    linterOptions: { reportUnusedDisableDirectives: "off" },
  },
  {
    files: ["**/*.{js,jsx,mjs}"],
    linterOptions: { reportUnusedDisableDirectives: "off" },
  },
  ...copyrightHeaderConfig({ bumpYear: true }),
];
