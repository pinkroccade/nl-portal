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

// Browserplatform-poort (zie site/development/walkthrough-frontend.md).
//
// Twee harde eisen uit de walkthrough worden hier bewaakt:
//
//   1. Netwerkverkeer loopt via ApiProvider (@nl-portal/nl-portal-api). Die stuurt
//      `credentials: "same-origin"` en de CSRF-header `X-XSRF-TOKEN` mee. Een
//      handgeschreven `fetch` of `XMLHttpRequest` mist die header en krijgt in
//      productie een 403 op elke mutatie -- een fout die pas bij de gebruiker opvalt.
//   2. Geen token of sessiegegeven in `localStorage` of `sessionStorage`. De sessie
//      leeft in een http-only cookie; browseropslag is leesbaar voor elk script op
//      de pagina en overleeft het uitloggen.
//
// Bestaande, bewust toegestane gevallen staan in de code met een
// `eslint-disable-next-line` en een reden erbij. Een nieuwe uitzondering hoort
// dezelfde behandeling te krijgen, niet een verruiming van deze configuratie.

const API_BOODSCHAP =
  "Geen kale fetch/XMLHttpRequest: laat netwerkverkeer via ApiProvider " +
  "(@nl-portal/nl-portal-api) lopen, die credentials: 'same-origin' en de " +
  "CSRF-header X-XSRF-TOKEN meestuurt. De benoemde uitzondering is " +
  "loadFrontendConfig in user-interface/src/utils/frontend-config.ts (anonieme " +
  "GET op /public/frontend). Een binaire download of multipart-upload die " +
  "ApiProvider niet kan doen: gebruik useSessieFetch() uit " +
  "@nl-portal/nl-portal-authentication, dat credentials, CSRF en de melding van " +
  "een verlopen sessie (401) regelt. Moet het toch met kale fetch: zet er een " +
  "eslint-disable met reden bij en stuur csrfHeaders() mee.";

const opslagBoodschap = (naam) =>
  `Geen ${naam} in packages/**: de sessie leeft in een http-only cookie en ` +
  "browseropslag is leesbaar voor elk script op de pagina. Houd state in React " +
  "of haal hem op via ApiProvider. Is een voorkeur zonder sessiewaarde echt " +
  `nodig, zet er dan een eslint-disable met reden bij.`;

const gedeeldeRegels = {
  "no-restricted-syntax": [
    "error",
    {
      selector: "CallExpression[callee.name='fetch']",
      message: API_BOODSCHAP,
    },
    {
      selector: "Identifier[name='XMLHttpRequest']",
      message: API_BOODSCHAP,
    },
  ],
  "no-restricted-properties": [
    "error",
    // `fetch` kan ook via het globale object worden aangesproken; die route
    // ontsnapt aan de selector hierboven.
    ...["window", "globalThis", "global"].map((object) => ({
      object,
      property: "fetch",
      message: API_BOODSCHAP,
    })),
    // Zowel de kale `localStorage.x` als de omweg `window.localStorage.x`.
    ...["localStorage", "sessionStorage"].flatMap((opslag) => [
      { object: opslag, message: opslagBoodschap(opslag) },
      { object: "window", property: opslag, message: opslagBoodschap(opslag) },
    ]),
  ],
};

// Tests mogen fetch en de opslag wel aanspreken: ze stubben het platform juist
// om het gedrag van de productiecode te kunnen aantonen.
const TESTBESTANDEN = [
  "packages/**/tests/**",
  "packages/**/mocks/**",
  "packages/**/mock/**",
  "packages/**/*.test.{ts,tsx,js,jsx}",
  "packages/**/setupTests.{ts,tsx}",
  // De e2e-suite is Node-code die de stack van buiten aanroept (admin-API van Keycloak); het is geen browsercode van het portaal.
  "packages/e2e/**",
];

export const browserPlatformConfig = [
  {
    files: ["packages/**/*.{ts,tsx,js,jsx,mjs}"],
    ignores: [
      "**/node_modules/**",
      "**/dist/**",
      "**/build/**",
      "**/generated/**",
      ...TESTBESTANDEN,
    ],
    languageOptions: { sourceType: "module", ecmaVersion: "latest" },
    rules: gedeeldeRegels,
  },
];
