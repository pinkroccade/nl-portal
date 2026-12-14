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
import { CombinedGraphQLErrors, ServerError } from "@apollo/client";
import { SESSIE_VERLOPEN_STATUSSEN } from "@nl-portal/nl-portal-authentication";

/** De vier uitkomsten die de burger ziet (ADR 0028, besluit 3). */
export type FoutUitkomst =
  | "module-niet-beschikbaar"
  | "koppelingsfout"
  | "sessie-verlopen"
  | "onverwacht";

export interface PortaalFout {
  uitkomst: FoutUitkomst;
  /**
   * De `extensions.code` van de zwaarste GraphQL-fout, ongewijzigd (ook een onbekende code), zodat een pagina een bekende
   * weigering zoals `AFVAL_GEEN_ADRES` herkent. Ontbreekt bij HTTP- en netwerkfouten (aanvulling op ADR 0028).
   */
  code?: string;
  /** Het referentienummer uit `extensions.correlatieId`, ongewijzigd; staat ook in de backendlogregel. */
  correlatieId?: string;
  /** De module uit `extensions.module`, als de backend die meldt. */
  module?: string;
}

/**
 * De ene tabel van backendcode naar uitkomst (`foutcodes.snapshot`, GraphQL en REST). Een onbekende code valt terug op
 * "onverwacht". `GEEN_TOEGANG` (geen BSN of KVK in de sessie) heeft nog geen eigen gedrag: zie de open vraag in ADR 0028.
 */
export const FOUTCODE_UITKOMST: Record<string, FoutUitkomst> = {
  MODULE_NOT_AVAILABLE: "module-niet-beschikbaar",
  ENDPOINT_NIET_GEREGISTREERD: "module-niet-beschikbaar",
  KOPPELING_FOUT: "koppelingsfout",
  MODULE_NIET_GECONFIGUREERD: "koppelingsfout",
  TENANT_ONTBREEKT: "koppelingsfout",
  VIRUSSCAN_NIET_BESCHIKBAAR: "koppelingsfout",
  UNAUTHENTICATED: "sessie-verlopen",
  ONBEKENDE_FOUT: "onverwacht",
  GEEN_TOEGANG: "onverwacht",
  BESTAND_TE_GROOT: "onverwacht",
  MIME_TYPE_NIET_TOEGESTAAN: "onverwacht",
  VIRUS_GEVONDEN: "onverwacht",
  // Weigeringen van de module afval (#930). Ze staan op "onverwacht" als terugval voor een plek buiten Mijn afval; de pagina Mijn afval (`AfvalPage.tsx`) herkent ze op `code` en toont per code een eigen melding (ADR 0028).
  AFVAL_ADRES_ONBEKEND: "onverwacht",
  AFVAL_ALLEEN_VOOR_BURGER: "onverwacht",
  AFVAL_GEEN_ADRES: "onverwacht",
  AFVAL_INSCHRIJFDATUM_ONTBREEKT: "onverwacht",
  AFVAL_NIET_BIJ_MACHTIGING: "onverwacht",
  AFVAL_PERIODE_ONGELDIG: "onverwacht",
};

// Volgorde bij meerdere GraphQL-fouten in één antwoord: de zwaarste uitkomst wint.
const ERNST: FoutUitkomst[] = [
  "sessie-verlopen",
  "module-niet-beschikbaar",
  "koppelingsfout",
  "onverwacht",
];

/**
 * Vertaalt een HTTP-status buiten GraphQL om: 401 en de 403 van de origin-/CSRF-controle van de BFF zijn een verlopen
 * sessie, 503 en 404 komen van de modulegate. Voor REST-aanroepen met een eigen `fetch` (upload, download).
 */
export const vertaalRestStatus = (status: number): FoutUitkomst => {
  if (SESSIE_VERLOPEN_STATUSSEN.includes(status)) return "sessie-verlopen";
  if (status === 404 || status === 503) return "module-niet-beschikbaar";
  return "onverwacht";
};

const tekst = (waarde: unknown) =>
  typeof waarde === "string" ? waarde : undefined;

/** Vertaalt een fout van Apollo (GraphQL-fout, HTTP-status of netwerkfout) naar een van de vier uitkomsten. */
export const vertaalFout = (error: unknown): PortaalFout => {
  if (CombinedGraphQLErrors.is(error)) {
    const fouten = error.errors.map((fout): PortaalFout => {
      const extensions = fout.extensions ?? {};
      const code = tekst(extensions.code);
      const correlatieId = tekst(extensions.correlatieId);
      const module = tekst(extensions.module);
      return {
        uitkomst: FOUTCODE_UITKOMST[code ?? ""] ?? "onverwacht",
        ...(code && { code }),
        ...(correlatieId && { correlatieId }),
        ...(module && { module }),
      };
    });
    const zwaarste = [...fouten].sort(
      (a, b) => ERNST.indexOf(a.uitkomst) - ERNST.indexOf(b.uitkomst),
    )[0];
    return zwaarste ?? { uitkomst: "onverwacht" };
  }
  if (ServerError.is(error)) {
    return { uitkomst: vertaalRestStatus(error.statusCode) };
  }
  return { uitkomst: "onverwacht" };
};
