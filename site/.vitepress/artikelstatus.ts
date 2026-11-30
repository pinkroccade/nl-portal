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

// Artikelstatus in de frontmatter (`status: outdated | needs-review`). De badge bovenaan de pagina
// (theme/ArtikelStatus.vue) en de test die onbekende waarden afkeurt delen deze lijst.

export const ARTIKELSTATUSSEN = {
  outdated: { label: "Verouderd", uitleg: "Deze pagina is verouderd en komt niet meer overeen met de huidige werking." },
  "needs-review": { label: "Review nodig", uitleg: "Deze pagina moet nagelopen worden: de inhoud kan afwijken van de huidige werking." },
} as const;

export type Artikelstatus = keyof typeof ARTIKELSTATUSSEN;

export const isArtikelstatus = (waarde: unknown): waarde is Artikelstatus =>
  typeof waarde === "string" && Object.hasOwn(ARTIKELSTATUSSEN, waarde);
