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
import { gql } from "@apollo/client";

/** Het afvalverbruik van het eigen woonadres in één belastingjaar (#931); het adres komt uit de BRP, nooit uit een argument. */
export const QUERY_GET_AFVAL_VERBRUIK = gql`
  query GetAfvalVerbruik($belastingjaar: Int!) {
    afvalVerbruik(belastingjaar: $belastingjaar) {
      adres {
        straat
        huisnummer
        huisletter
        huisnummertoevoeging
        postcode
        woonplaats
      }
      belastingjaar
      inschrijfdatum
      inschrijfdatumNauwkeurigheid
      inschrijfdatumOnvolledig
      ledigingen {
        datumTijd
        fractieCode
        fractieOmschrijving
        gewichtInKg
      }
      stortingen {
        datumTijd
        fractieCode
        fractieOmschrijving
        volumeInLiters
        containerTitel
        containerId
      }
    }
  }
`;

/** De belastingjaren die de jaarkiezer aanbiedt. */
export const QUERY_GET_AFVAL_BELASTINGJAREN = gql`
  query GetAfvalBelastingjaren {
    afvalBelastingjaren {
      eerste
      laatste
    }
  }
`;

/**
 * De contactlink van de gemeente (#1003), los van de andere queries: een fout van een niet-nullable veld maakt de hele
 * `data` leeg, en de link is juist bij een fout nodig.
 */
export const QUERY_GET_AFVAL_CONTACT_URL = gql`
  query GetAfvalContactUrl {
    afvalContactUrl
  }
`;
