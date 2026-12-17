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
import CasesPage from "../../../pages/CasesPage";
import TestProvider, { testPaths } from "../../../providers/TestProvider";
import { getProduct } from "../data/product.mock";
import { getUnopenedBerichten } from "../data/unopened-berichten";
import { getZaken } from "../data/zaken.mock";

const routes = [
  {
    path: testPaths.cases,
    children: [
      {
        index: true,
        element: <CasesPage />,
      },
    ],
  },
];

export const MockCasesPage = () => (
  <TestProvider
    mocks={[
      getProduct,
      getUnopenedBerichten,
      getZaken({ pageSize: 10, isOpen: true }),
      getZaken({ pageSize: 10, isOpen: false }),
      getZaken({ pageSize: 10, isOpen: false, page: 1 }),
      getZaken({ pageSize: 10, isOpen: false, page: 1, identificatie: "" }),
    ]}
    routes={routes}
    initialIndex={0}
    initialEntries={[testPaths.cases]}
  ></TestProvider>
);

const vergunningBron = {
  sleutel: "vergunningen",
  label: "vergunningsysteem",
  __typename: "ZaakBronVerwijzing",
};

const vergunningZaak = {
  uuid: "6f268986-17c2-4045-9340-94101bfad3ca",
  omschrijving: "",
  identificatie: "VERG-2024-001",
  zaaktype: { identificatie: "VERGUNNING", __typename: "ZaakType" },
  startdatum: "2024-03-01",
  bron: vergunningBron,
  status: {
    statustype: { isEindstatus: false, __typename: "ZaakStatusType" },
    __typename: "ZaakStatus",
  },
  __typename: "Zaak",
};

const ontbrekendeVergunningen = {
  bronlabel: "vergunningsysteem",
  correlatieId: "corr-1234",
  reden: "NIET_BEREIKBAAR" as const,
};

const paginaMet = (
  open: Parameters<typeof getZaken>[0]["content"],
  ontbrekend: (typeof ontbrekendeVergunningen)[],
) => [
  getProduct,
  getUnopenedBerichten,
  getZaken({
    pageSize: 10,
    isOpen: true,
    content: open,
    ontbrekendeBronnen: ontbrekend,
  }),
  // Een bron die niet antwoordt, ontbreekt in beide lijsten.
  getZaken({
    pageSize: 10,
    isOpen: false,
    content: [],
    ontbrekendeBronnen: ontbrekend,
  }),
];

const lopendeZaken = () =>
  getZaken({ pageSize: 10, isOpen: true }).result.data.getZaken.content;

const renderMet = (mocks: ReturnType<typeof paginaMet>) => (
  <TestProvider
    mocks={mocks}
    routes={routes}
    initialIndex={0}
    initialEntries={[testPaths.cases]}
  ></TestProvider>
);

/** Zaken uit twee bronnen in één lijst; er ontbreekt geen bron. */
export const MockCasesPageMeerdereBronnen = () =>
  renderMet(paginaMet([...lopendeZaken(), vergunningZaak], []));

/** De hoofdbron antwoordde; het vergunningsysteem niet. */
export const MockCasesPageOnvolledig = () =>
  renderMet(paginaMet(lopendeZaken(), [ontbrekendeVergunningen]));

/** Geen enkele zaak, maar wel een bron die niet antwoordde: leeg is niet bewezen. */
export const MockCasesPageAlleenOntbrekend = () =>
  renderMet(paginaMet([], [ontbrekendeVergunningen]));
