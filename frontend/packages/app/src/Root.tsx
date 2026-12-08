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
import {
  RouterProvider,
  UnexpectedErrorPage,
} from "@nl-portal/nl-portal-user-interface";
import App from "./App";
import { routes } from "./constants/routes";
import verifyConfig from "./util/verify-config";
import { menuItems } from "./constants/menu-items.tsx";
import { CUSTOM_MESSAGES } from "./i18n/custom-messages/custom-messages";
import { HeaderLogo } from "./components/HeaderLogo";

const errorPage = {
  customMessages: CUSTOM_MESSAGES,
  headerLogo: <HeaderLogo />,
};

// Zonder runtime-configuratie kan de router niets laden: toon dan de foutpagina in plaats van een wit scherm.
const Root = () =>
  verifyConfig() ? (
    <UnexpectedErrorPage {...errorPage} />
  ) : (
    <RouterProvider
      element={<App />}
      routes={routes}
      navigationItems={menuItems}
      errorPage={errorPage}
    />
  );

export default Root;
