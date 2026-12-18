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

/** De uitkomsten die de burger ziet (ADR 0028, besluit 3; `geen-toegang` uit #1172, de vier uploaduitkomsten uit #1190). */
export type FoutUitkomst =
  | "module-niet-beschikbaar"
  | "koppelingsfout"
  | "sessie-verlopen"
  | "geen-toegang"
  | "bestand-verdacht"
  | "bestand-te-groot"
  | "bestandstype-niet-toegestaan"
  | "bestand-niet-controleerbaar"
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
 * "onverwacht". `GEEN_TOEGANG` (de ingelogde inwoner mag dit object of deze gegevens niet zien) is een eigen uitkomst: de sessie blijft staan (#1172).
 */
export const FOUTCODE_UITKOMST: Record<string, FoutUitkomst> = {
  MODULE_NOT_AVAILABLE: "module-niet-beschikbaar",
  ENDPOINT_NIET_GEREGISTREERD: "module-niet-beschikbaar",
  KOPPELING_FOUT: "koppelingsfout",
  MODULE_NIET_GECONFIGUREERD: "koppelingsfout",
  TENANT_ONTBREEKT: "koppelingsfout",
  VIRUSSCAN_NIET_BESCHIKBAAR: "bestand-niet-controleerbaar",
  UNAUTHENTICATED: "sessie-verlopen",
  ONBEKENDE_FOUT: "onverwacht",
  GEEN_TOEGANG: "geen-toegang",
  // Uploadweigeringen (#1190): elke code een eigen uitkomst met een eigen inwonertekst, zonder virusnaam of technische details.
  BESTAND_TE_GROOT: "bestand-te-groot",
  MIME_TYPE_NIET_TOEGESTAAN: "bestandstype-niet-toegestaan",
  VIRUS_GEVONDEN: "bestand-verdacht",
  // Weigeringen van de module afval (#930). Ze staan op "onverwacht" als terugval voor een plek buiten Mijn afval; de pagina Mijn afval (`AfvalPage.tsx`) herkent ze op `code` en toont per code een eigen melding (ADR 0028).
  AFVAL_ADRES_ONBEKEND: "onverwacht",
  AFVAL_ALLEEN_VOOR_BURGER: "onverwacht",
  AFVAL_GEEN_ADRES: "onverwacht",
  AFVAL_INSCHRIJFDATUM_ONTBREEKT: "onverwacht",
  AFVAL_NIET_BIJ_MACHTIGING: "onverwacht",
  AFVAL_PERIODE_ONGELDIG: "onverwacht",
  // Een pagina of paginagrootte buiten de grenzen van de zakenlijst (#1099, ZB-D2): de frontend vraagt dat zelf nooit, dus "onverwacht".
  ZAKEN_PAGINERING_ONGELDIG: "onverwacht",
};

// Volgorde bij meerdere GraphQL-fouten in één antwoord: de zwaarste uitkomst wint.
const ERNST: FoutUitkomst[] = [
  "sessie-verlopen",
  "module-niet-beschikbaar",
  "koppelingsfout",
  "geen-toegang",
  "bestand-verdacht",
  "bestand-te-groot",
  "bestandstype-niet-toegestaan",
  "bestand-niet-controleerbaar",
  "onverwacht",
];

/**
 * Vertaalt de HTTP-status van een REST-aanroep met een eigen `fetch` (upload, download): alleen 401 is een verlopen sessie. Een 403
 * is `GeenToegangException` van de eigen backend (`GEEN_TOEGANG`: geen toegang tot dit object) en laat de sessie staan; een
 * bron-401 of -403 komt als 502 `KOPPELING_FOUT` (ADR 0030, besluit 5). 503 en 404 komen van de modulegate. De 403 van de
 * origin-/CSRF-controle van de BFF herkent `useSessieFetch` zelf en laat de sessiestatus controleren.
 */
export const vertaalRestStatus = (status: number): FoutUitkomst => {
  if (status === 401) return "sessie-verlopen";
  if (status === 403) return "geen-toegang";
  if (status === 404 || status === 503) return "module-niet-beschikbaar";
  return "onverwacht";
};

const tekst = (waarde: unknown) =>
  typeof waarde === "string" ? waarde : undefined;

/**
 * Vertaalt een mislukt REST-antwoord (`!response.ok`) van een eigen `fetch` naar een uitkomst. De `code` uit de
 * `problem+json`-body (ADR 0031) wint, zodat een upload per weigering een eigen tekst krijgt (`VIRUS_GEVONDEN`,
 * `BESTAND_TE_GROOT`, ...). Een onbekende code, een code die op "onverwacht" staat en een antwoord zonder JSON-body vallen terug
 * op de HTTP-status ([vertaalRestStatus]). Leest een kloon, zodat de aanroeper de body nog kan lezen.
 */
export const vertaalRestAntwoord = async (
  response: Response,
): Promise<PortaalFout> => {
  let code: string | undefined;
  try {
    const body: unknown = await response.clone().json();
    code =
      typeof body === "object" && body !== null
        ? tekst((body as { code?: unknown }).code)
        : undefined;
  } catch {
    code = undefined;
  }
  const uitkomstVanCode = FOUTCODE_UITKOMST[code ?? ""];
  if (uitkomstVanCode && uitkomstVanCode !== "onverwacht") {
    return { uitkomst: uitkomstVanCode, code };
  }
  return {
    uitkomst: vertaalRestStatus(response.status),
    ...(code && { code }),
  };
};

/** Vertaalt een fout van Apollo (GraphQL-fout, HTTP-status of netwerkfout) naar een van de uitkomsten. */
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
    // Een HTTP-403 op GraphQL komt alleen van de origin-/CSRF-controle van de BFF: GEEN_TOEGANG is daar een GraphQL-fout met status 200.
    return {
      uitkomst:
        error.statusCode === 403
          ? "sessie-verlopen"
          : vertaalRestStatus(error.statusCode),
    };
  }
  return { uitkomst: "onverwacht" };
};
