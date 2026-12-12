/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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

/**
 * Identiteit van een zaak. Zonder `bron` geldt de hoofdbron; `bron` wordt
 * aangesloten zodra het GraphQL-veld bestaat (#1099, #1102).
 */
export interface ZaakReferentie {
  uuid: string;
  bron?: string;
}

/** Pad van de zaakdetailpagina; `uuid` mag een routeparameter zijn (`:id`). */
export const zaakPad = (ref: ZaakReferentie): string =>
  `/zaken/zaak/${ref.uuid}`;

/** Apollo-cachesleutel (`keyFields`-functie) van een `Zaak`. */
export const zaakCacheSleutel = (ref: ZaakReferentie): string =>
  `Zaak:${JSON.stringify(
    ref.bron === undefined
      ? { uuid: ref.uuid }
      : { bron: ref.bron, uuid: ref.uuid },
  )}`;

/** Sleutel voor een zaak in een lijst (React `key`). */
export const zaakLijstSleutel = (ref: ZaakReferentie): string =>
  ref.bron === undefined ? ref.uuid : `${ref.bron}:${ref.uuid}`;

/** Pad (zonder basis-URI) van de inhoud van een zaakdocument. */
export const zaakDocumentPad = (
  _ref: ZaakReferentie,
  documentId: string,
): string => `/zakenapi/zaakdocument/${documentId}/content`;
