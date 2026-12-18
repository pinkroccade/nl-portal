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

/** De velden van een zaak zoals een zakenlijst hem toont. */
export const ZAAK_LIJST_ITEM_FIELDS = gql`
  fragment ZaakLijstItem on Zaak {
    uuid
    omschrijving
    identificatie
    zaaktype {
      identificatie
      omschrijving
    }
    startdatum
    bron {
      sleutel
      label
    }
    status {
      statustype {
        isEindstatus
        omschrijving
      }
    }
  }
`;

export const QUERY_GET_ZAKEN = gql`
  query GetZaken(
    $page: Int
    $pageSize: Int
    $zaakTypeUrl: String
    $isOpen: Boolean
    $identificatie: String
    $identificatieContains: String
  ) {
    getZaken(
      page: $page
      pageSize: $pageSize
      zaakTypeUrl: $zaakTypeUrl
      isOpen: $isOpen
      identificatie: $identificatie
      identificatieContains: $identificatieContains
    ) {
      content {
        ...ZaakLijstItem
      }
      totalElements
      totalPages
      # De bronnen die niet antwoordden: de lijst is dan onvolledig en de inwoner krijgt een melding.
      ontbrekendeBronnen {
        bronlabel
        correlatieId
        reden
      }
      # De bronnen hebben mogelijk meer zaken dan hier te tonen zijn: de inwoner krijgt een melding.
      afgekapt
    }
  }

  ${ZAAK_LIJST_ITEM_FIELDS}
`;
