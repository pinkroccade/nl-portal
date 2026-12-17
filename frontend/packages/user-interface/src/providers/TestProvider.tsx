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
import { ReactElement } from "react";
import {
  LocalizationProvider,
  MockWrapper,
} from "@nl-portal/nl-portal-localization";
import { MockedResponse } from "@apollo/client/testing";
import type { ApolloLink } from "@apollo/client";
import { MockedProvider } from "@apollo/client/testing/react";
import { zaakPad } from "@nl-portal/nl-portal-api";
import { Outlet, RouteObject } from "react-router";
import { Paths, definePaths } from "../interfaces/paths";
import { NotificationProvider } from "../contexts/NotificationContext";
import { AppProvider } from "../contexts/AppContext";
import { FrontendConfigProvider } from "../contexts/FrontendConfigContext";
import { RouterProvider } from "../contexts/RouterContext";
import { NavigationItem } from "../interfaces/navigation-item";
import {
  ArchiveIcon,
  CarIcon,
  CheckCircleIcon,
  EuroIcon,
  GridIcon,
  InboxIcon,
  UserIcon,
} from "@gemeente-denhaag/icons";
import PageMetaData from "../components/PageMetaData";
import { UserProvider } from "../contexts/UserContext";
import { Themes } from "../interfaces/themes";

export const testPaths = definePaths({
  noMatch: "/404",
  overview: "/",
  cases: "/zaken",
  case: (id = ":id", bron?: string) => zaakPad({ uuid: String(id), bron }),
  tasks: "/taken",
  task: (id = ":id") => `/taken/taak/${id}`,
  messages: "/berichten",
  message: (id = ":id") => `/berichten/bericht/${id}`,
  products: "/producten",
  themeOverview: (type = ":type") => `/${type}`,
  themeList: (type = ":type", productTypeSlug = ":productTypeSlug") =>
    `/${type}/${productTypeSlug}`,
  themeDetails: (
    type = ":type",
    productTypeSlug = ":productTypeSlug",
    id = ":id",
  ) => `/${type}/${productTypeSlug}/${id}`,
  themeHistory: (
    type = ":type",
    productTypeSlug = ":productTypeSlug",
    id = ":id",
  ) => `/${type}/${productTypeSlug}/${id}/geschiedenis`,
  themeMutate: (
    type = ":type",
    productTypeSlug = ":productTypeSlug",
    id = ":id",
  ) => `/${type}/${productTypeSlug}/${id}/wijzig`,
  account: "/account",
  changeContactInfo: (type = ":type") => `/account/wijzig/${type}`,
  afval: "/afval",
});

export const testNavigationItems: NavigationItem[][] = [
  [
    {
      titleTranslationKey: "overview",
      path: testPaths.overview,
      icon: GridIcon,
    },
  ],
  [
    {
      titleTranslationKey: "tasks",
      path: testPaths.tasks,
      icon: CheckCircleIcon,
    },
    {
      titleTranslationKey: "cases",
      path: testPaths.cases,
      icon: ArchiveIcon,
    },
    {
      titleTranslationKey: "messages",
      path: testPaths.messages,
      icon: InboxIcon,
      hasMessagesCount: true,
    },
  ],
  [
    {
      titleTranslationKey: "belastingzaken",
      path: testPaths.themeOverview("belastingzaken"),
      icon: EuroIcon,
      themeSlug: "belastingzaken",
    },
    {
      titleTranslationKey: "parkeren",
      path: testPaths.themeOverview("parkeren"),
      icon: CarIcon,
      themeSlug: "parkeren",
    },
    {
      titleTranslationKey: "inkomensondersteuning",
      path: testPaths.themeOverview("inkomensondersteuning"),
      icon: EuroIcon,
      themeSlug: "inkomensondersteuning",
    },
  ],
  [
    {
      titleTranslationKey: "account",
      path: testPaths.account,
      icon: UserIcon,
    },
  ],
];

const TestContent = ({
  mocks,
  paths,
  themes,
  link,
}: {
  //eslint-disable-next-line @typescript-eslint/no-explicit-any
  mocks: MockedResponse<Record<string, any>>[];
  paths: Paths;
  themes?: Themes;
  link?: ApolloLink;
}) => {
  return (
    <MockWrapper>
      <MockedProvider mocks={mocks} link={link}>
        <LocalizationProvider>
          <NotificationProvider>
            {/* Dezelfde volgorde als in App.tsx: UserProvider leest de frontendconfiguratie (moduleschakelaars). */}
            <FrontendConfigProvider restUri="">
              <UserProvider>
                <AppProvider>
                  <PageMetaData />
                  <Outlet context={{ paths, themes }} />
                </AppProvider>
              </UserProvider>
            </FrontendConfigProvider>
          </NotificationProvider>
        </LocalizationProvider>
      </MockedProvider>
    </MockWrapper>
  );
};

const TestProvider = ({
  mocks,
  paths = testPaths,
  routes,
  navigationItems = testNavigationItems,
  initialIndex,
  initialEntries,
  link,
}: {
  mocks: MockedResponse<Record<string, unknown>>[];
  paths?: Paths;
  routes: RouteObject[];
  navigationItems?: NavigationItem[][];
  initialIndex?: number;
  initialEntries?: string[];
  /** Een eigen Apollo-link in plaats van de mock-link, bijvoorbeeld om de context van een aanroep vast te leggen. */
  link?: ApolloLink;
}): ReactElement => {
  return (
    <RouterProvider
      element={<TestContent mocks={mocks} paths={paths} link={link} />}
      routes={routes}
      navigationItems={navigationItems}
      test={{
        initialIndex,
        initialEntries,
      }}
    />
  );
};

export default TestProvider;
