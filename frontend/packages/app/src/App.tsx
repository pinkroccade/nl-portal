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
import "@fontsource-variable/source-sans-3";
import "@gemeente-denhaag/design-tokens";
import "@nl-portal/nl-portal-user-interface/index.css";
import "@nl-portal/nl-portal-authentication/index.css";
import "./styles/nl-portal-design-tokens.css";
import "./styles/pinkroccade-theme.css";
import { SessionProvider } from "@nl-portal/nl-portal-authentication";
import { LocalizationProvider } from "@nl-portal/nl-portal-localization";
import {
  AppProvider,
  FrontendApiProvider,
  FrontendConfigProvider,
  NotificationProvider,
  UserProvider,
  LoginKop,
  LoginVoet,
  ToegankelijkheidPage,
} from "@nl-portal/nl-portal-user-interface";
import { CUSTOM_MESSAGES } from "./i18n/custom-messages/custom-messages";
import { config } from "./constants/config";
import { ScrollRestoration, useLocation } from "react-router";
import { paths } from "./constants/paths";
import CustomLayout from "./components/CustomLayout.tsx";
import { HeaderLogo } from "./components/HeaderLogo.tsx";

/**
 * De pagina /toegankelijkheid is publiek: ze staat buiten SessionProvider, zodat een anonieme bezoeker niet naar de
 * inlogpagina gaat, en buiten de ingelogde layout. Alleen thema en vertalingen zijn nodig om het thema te meten.
 */
const App = () => {
  const { pathname } = useLocation();
  const publiek = pathname.replace(/\/+$/, "") === paths.toegankelijkheid;

  return (
    <div>
      <LocalizationProvider customMessages={CUSTOM_MESSAGES}>
        <FrontendConfigProvider restUri={config.REST_URI}>
          {publiek ? (
            <>
              <LoginKop logo={<HeaderLogo />} />
              <ToegankelijkheidPage />
              <LoginVoet />
            </>
          ) : (
            <SessionProvider
              loginKop={<LoginKop logo={<HeaderLogo />} />}
              loginVoet={<LoginVoet />}
              autoIdleSessionLogout={
                config.AUTO_IDLE_SESSION_LOGOUT !== "false"
              }
            >
              <FrontendApiProvider
                graphqlUri={config.GRAPHQL_URI}
                restUri={config.REST_URI}
              >
                <NotificationProvider>
                  <UserProvider>
                    <AppProvider>
                      <CustomLayout />
                    </AppProvider>
                  </UserProvider>
                </NotificationProvider>
              </FrontendApiProvider>
            </SessionProvider>
          )}
        </FrontendConfigProvider>
      </LocalizationProvider>
      <ScrollRestoration />
    </div>
  );
};

export default App;
