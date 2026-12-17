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
import { gql } from "@apollo/client";

export const QUERY_GET_ZAAK = gql`
  query GetZaak($id: UUID!, $bron: String) {
    getZaak(id: $id, bron: $bron) {
      uuid
      bron {
        sleutel
        label
      }
      url
      omschrijving
      identificatie
      zaaktype {
        identificatie
        omschrijving
      }
      startdatum
      status {
        datumStatusGezet
        statustype {
          omschrijving
          isEindstatus
        }
        substatussen {
          uuid
          omschrijving
          tijdstip
        }
      }
      statusGeschiedenis {
        datumStatusGezet
        statustype {
          omschrijving
          isEindstatus
        }
        substatussen {
          uuid
          omschrijving
          tijdstip
        }
      }
      statussen {
        omschrijving
      }
      documenten {
        documentapi
        bestandsnaam
        bestandsomvang
        creatiedatum
        formaat
        identificatie
        titel
        uuid
      }
      zaakdetails {
        data
        zaak
      }
      resultaat {
        toelichting
        resultaattype {
          omschrijvingGeneriek
        }
      }
    }
  }
`;
