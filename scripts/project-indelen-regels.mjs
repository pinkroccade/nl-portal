#!/usr/bin/env node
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
// Indelingsregels voor het GitHub-project "NL Portal overzicht per onderdeel" (#984): puur, zonder gh.
// `indeel` leidt Thema, Onderdeel, Fase en Risico af uit de titel, de labels en het ouder-item;
// scripts/project-indelen.mjs is het CLI dat de waarden in het project zet.

/** De Onderdeel-opties van het project, in de volgorde van het veld. */
export const ONDERDELEN = Object.freeze([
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
]);

/** De regels voor Onderdeel, in volgorde: de eerste treffer wint. */
const ONDERDEEL_REGELS = [
  { onderdeel: "Security", prefixes: ["security(", "security:"] },
  { onderdeel: "Core · payment", bevat: /payment-direct/i },
  { onderdeel: "Functies · MijnAfval", bevat: /afval|diftar/i },
  { onderdeel: "Documentatie · docs en i18n", prefixes: ["docs(", "docs:"] },
  { onderdeel: "Core · performance", prefixes: ["perf:", "perf("] },
  {
    onderdeel: "Core · frontend",
    prefixes: ["feat(frontend)", "fix(frontend)", "chore(frontend)", "refactor(frontend)", "test(frontend)"],
  },
  { onderdeel: "Functies · Communicatie en klantcontact", bevat: /openklant/i },
  { onderdeel: "Functies · MijnTaken", prefixes: ["fix(taak)", "feat(taak)"] },
];

/** De regels voor Risico, in volgorde: de eerste treffer wint. */
const RISICO_REGELS = [
  { risico: "kritiek", labels: ["severity:critical"] },
  { risico: "hoog", labels: ["severity:high", "risico:hoog"] },
  { risico: "laag", labels: ["risico:laag"] },
];

/** Thema is het deel vóór " · "; "Security" en "Nog te bepalen" zijn hun eigen thema. */
export function themaVan(onderdeel) {
  return onderdeel.split(" · ")[0];
}

function eigenOnderdeel(titel) {
  for (const regel of ONDERDEEL_REGELS) {
    const past =
      regel.prefixes !== undefined
        ? regel.prefixes.some((prefix) => titel.startsWith(prefix))
        : regel.bevat.test(titel);
    if (past) return regel.onderdeel;
  }
  return undefined;
}

function eigenRisico(labels) {
  for (const regel of RISICO_REGELS) {
    if (regel.labels.some((label) => labels.includes(label))) return regel.risico;
  }
  return undefined;
}

/**
 * Leidt Thema, Onderdeel, Fase en Risico af. Een eigen regel wint van overerving; een kind erft
 * Onderdeel en Fase van `ouder` (dezelfde velden, of null) als de eigen regels niets opleveren.
 * Elk veld is undefined als geen regel past.
 */
export function indeel({ titel = "", labels = [], ouder = null } = {}) {
  const onderdeel = eigenOnderdeel(titel) ?? ouder?.onderdeel ?? undefined;
  const fase = labels.includes("blokkeert-1.0") ? "1.0" : ouder?.fase;
  return {
    thema: onderdeel === undefined ? undefined : themaVan(onderdeel),
    onderdeel,
    fase,
    risico: eigenRisico(labels),
  };
}
