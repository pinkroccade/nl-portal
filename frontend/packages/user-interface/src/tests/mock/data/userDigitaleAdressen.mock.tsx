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
import { QUERY_GET_USER_DIGITALE_ADRESSEN } from "@nl-portal/nl-portal-api";

export const getUserDigitaleAdressen = {
  request: {
    query: QUERY_GET_USER_DIGITALE_ADRESSEN,
    variables: {},
  },
  result: {
    data: {
      getUserDigitaleAdressen: [
        {
          uuid: "a5f323d8-8c87-43c2-990b-eae03d721adf",
          waarde: "test2@test.nl",
          type: "EMAIL",
          omschrijving: "email",
          referentie: "",
          verificatieDatum: null,
          verificatieNeeded: false,
          __typename: "DigitaleAdresResponse",
        },
      ],
    },
  },
};

/** De digitale-adressen-query die met een GraphQL-fout met `code` (en optioneel een `correlatieId`) antwoordt. */
export const getUserDigitaleAdressenFout = (
  code: string,
  correlatieId?: string,
) => ({
  request: { query: QUERY_GET_USER_DIGITALE_ADRESSEN, variables: {} },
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
