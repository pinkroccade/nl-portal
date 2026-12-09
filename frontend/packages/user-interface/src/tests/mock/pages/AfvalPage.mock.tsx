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
import { ComponentProps } from "react";
import AfvalPage from "../../../pages/AfvalPage";
import TestProvider, { testPaths } from "../../../providers/TestProvider";
import { getAfvalBelastingjaren, getAfvalContactUrl } from "../data/afval.mock";

const routes = [
  {
    path: testPaths.afval,
    children: [{ index: true, element: <AfvalPage /> }],
  },
];

/**
 * De pagina met de jaren 2024 t/m 2026 en de contactlink van Oosterhout; `mocks` voegt de verbruiksantwoorden toe.
 * Een contactlink van `null` is een gemeente zonder `modules.afval.contactUrl`.
 */
export const MockAfvalPage = ({
  mocks = [],
  contactUrl,
  providerProps,
}: {
  mocks?: ComponentProps<typeof TestProvider>["mocks"];
  contactUrl?: string | null;
  providerProps?: Partial<ComponentProps<typeof TestProvider>>;
}) => (
  <TestProvider
    mocks={[
      getAfvalBelastingjaren(),
      contactUrl === undefined
        ? getAfvalContactUrl()
        : getAfvalContactUrl(contactUrl),
      ...mocks,
    ]}
    routes={routes}
    initialIndex={0}
    initialEntries={[testPaths.afval]}
    {...providerProps}
  />
);
