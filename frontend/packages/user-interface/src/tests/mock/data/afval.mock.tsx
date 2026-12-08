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
import {
  AfvalDatumNauwkeurigheid,
  GetAfvalBelastingjarenDocument,
  GetAfvalContactUrlDocument,
  GetAfvalVerbruikDocument,
  GetAfvalVerbruikQuery,
} from "@nl-portal/nl-portal-api";

export const CONTACT_URL = "https://www.oosterhout.nl/contact";

type Verbruik = GetAfvalVerbruikQuery["afvalVerbruik"];

/** Een verbruik zonder gegevens, ingeschreven in 2020 (dus geen inschrijfjaar-melding in 2024 of later). */
export const afvalVerbruik = (overrides: Partial<Verbruik> = {}): Verbruik => ({
  belastingjaar: 2026,
  inschrijfdatum: "2020-05-01",
  inschrijfdatumNauwkeurigheid: AfvalDatumNauwkeurigheid.Dag,
  inschrijfdatumOnvolledig: false,
  adres: {
    straat: "Markt",
    huisnummer: 12,
    huisletter: "A",
    huisnummertoevoeging: "2",
    postcode: "4901 EA",
    woonplaats: "Oosterhout",
  },
  ledigingen: [],
  stortingen: [],
  ...overrides,
});

/** Twee keer rest, één keer gft; rest en glas ook als storting, zodat kg en liter naast elkaar staan. */
export const afvalMetGegevens = (belastingjaar = 2026): Verbruik =>
  afvalVerbruik({
    belastingjaar,
    ledigingen: [
      {
        datumTijd: `${belastingjaar}-03-02T08:00:00Z`,
        fractieCode: "REST",
        fractieOmschrijving: "Restafval",
        gewichtInKg: 20,
      },
      {
        datumTijd: `${belastingjaar}-03-16T08:00:00Z`,
        fractieCode: "GFT",
        fractieOmschrijving: "Groente-, fruit- en tuinafval",
        gewichtInKg: 12.5,
      },
      {
        datumTijd: `${belastingjaar}-04-01T08:00:00Z`,
        fractieCode: "REST",
        fractieOmschrijving: "Restafval",
        gewichtInKg: 10,
      },
    ],
    stortingen: [
      {
        datumTijd: `${belastingjaar}-05-05T10:30:00Z`,
        fractieCode: "GLAS",
        fractieOmschrijving: "Glas",
        volumeInLiters: 120,
        containerTitel: "Glascontainer Markt",
        containerId: "G-1",
      },
      {
        datumTijd: `${belastingjaar}-05-12T10:30:00Z`,
        fractieCode: "REST",
        fractieOmschrijving: "Restafval",
        volumeInLiters: 50,
        containerTitel: "Restcontainer Markt",
        containerId: "R-1",
      },
    ],
  });

export const getAfvalBelastingjaren = (eerste = 2024, laatste = 2026) => ({
  request: { query: GetAfvalBelastingjarenDocument, variables: {} },
  result: { data: { afvalBelastingjaren: { eerste, laatste } } },
});

export const getAfvalContactUrl = (url: string | null = CONTACT_URL) => ({
  request: { query: GetAfvalContactUrlDocument, variables: {} },
  result: { data: { afvalContactUrl: url } },
});

export const getAfvalVerbruik = (verbruik: Verbruik) => ({
  request: {
    query: GetAfvalVerbruikDocument,
    variables: { belastingjaar: verbruik.belastingjaar },
  },
  result: { data: { afvalVerbruik: verbruik } },
});

/** De weigering of fout van de backend, zoals de BFF hem als `extensions.code` meegeeft. */
export const getAfvalVerbruikFout = (
  belastingjaar: number,
  code: string,
  correlatieId?: string,
) => ({
  request: { query: GetAfvalVerbruikDocument, variables: { belastingjaar } },
  result: {
    data: null,
    errors: [
      {
        message: "fout van de backend",
        extensions: { code, ...(correlatieId && { correlatieId }) },
      },
    ],
  },
});
