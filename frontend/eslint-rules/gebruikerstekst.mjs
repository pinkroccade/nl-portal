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
// Geen letterlijke gebruikerstekst in JSX (zie site/development/walkthrough-frontend.md, hoofdstuk 7).
//
// Elke tekst die een burger ziet loopt via `react-intl`, zodat nl-nl en en-gb samen blijven en
// een gemeente teksten kan overschrijven. Een letterlijke string in JSX valt pas in productie op,
// in de taal die niet is getest. Tests zijn uitgezonderd.
//
// Een bewust letterlijke waarde (een merknaam, een symbool) zet je als expressie in JSX
// (`{"NL Portal"}`) met een reden erbij, of met een eslint-disable en reden.
import reactPlugin from "eslint-plugin-react";

export const gebruikerstekstConfig = [
  {
    files: ["packages/*/src/**/*.tsx"],
    ignores: ["packages/*/src/tests/**"],
    plugins: { react: reactPlugin },
    rules: {
      "react/jsx-no-literals": ["error", { noStrings: false }],
    },
  },
];
