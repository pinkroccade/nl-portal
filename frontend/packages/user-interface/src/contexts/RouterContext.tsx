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
import React, {
  ComponentProps,
  ReactNode,
  useCallback,
  useMemo,
  useState,
} from "react";
import {
  createBrowserRouter,
  createMemoryRouter,
  RouteObject,
} from "react-router";
import { RouterProvider as ReactRouterProvider } from "react-router/dom";
import { NavigationItem } from "../interfaces/navigation-item";
import UnexpectedErrorPage from "../pages/UnexpectedErrorPage";

export interface RouterContextInterface {
  routes: RouteObject[];
  initNavigationItems: NavigationItem[][];
  navigationItems: NavigationItem[][];
  updateRoutes: (newRoutes: RouteObject[]) => void;
  updateNavigationItems: (newNavigationItems: NavigationItem[][]) => void;
}

const RouterContext = React.createContext<RouterContextInterface>(
  {} as RouterContextInterface,
);

interface Props {
  element: ReactNode;
  routes: RouteObject[];
  navigationItems: NavigationItem[][];
  errorPage?: ComponentProps<typeof UnexpectedErrorPage>;
  test?: {
    initialIndex?: number;
    initialEntries?: string[];
  };
}

export const RouterProvider = ({
  element,
  routes: initRoutes,
  navigationItems: initNavigationItems,
  errorPage,
  test,
}: Props) => {
  const [routes, setRoutes] = useState(initRoutes);
  const [navigationItems, setNavigationItems] = useState(
    initNavigationItems.map((group) => group.filter((item) => !item.themeSlug)),
  );

  const router = useMemo(() => {
    const route = {
      element,
      children: routes,
      handle: { label: "breadcrumb.overview" },
      errorElement: errorPage ? (
        <UnexpectedErrorPage {...errorPage} />
      ) : undefined,
    };

    return test
      ? createMemoryRouter([route], test)
      : createBrowserRouter([route]);
  }, [routes, element, errorPage, test]);

  const updateRoutes = (newRoutes: RouteObject[]) => {
    setRoutes(newRoutes);
  };

  // Stabiele identiteit: AppProvider heeft dit als effect-dependency en zou anders bij elke render opnieuw navigatie-items zetten.
  const updateNavigationItems = useCallback(
    (newNavigationItems: NavigationItem[][]) => {
      setNavigationItems(newNavigationItems);
    },
    [],
  );

  return (
    <RouterContext.Provider
      value={{
        routes,
        initNavigationItems,
        navigationItems,
        updateRoutes,
        updateNavigationItems,
      }}
    >
      <ReactRouterProvider router={router} />
    </RouterContext.Provider>
  );
};

export default RouterContext;
