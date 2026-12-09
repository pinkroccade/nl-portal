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
  GetOpenProductHoofdThemasByProductenDocument,
  GetOpenProductHoofdThemasByProductenQuery,
  GetUnopenedBerichtenCountDocument,
  PortaalFout,
} from "@nl-portal/nl-portal-api";
import { ACHTERGROND_HEADER } from "@nl-portal/nl-portal-authentication";
import {
  createContext,
  ReactNode,
  useContext,
  useEffect,
  useMemo,
  useState,
} from "react";
import { useLocation, useNavigationType } from "react-router";
import { stringToSlug } from "../utils/string-to-slug";
import RouterContext from "./RouterContext";
import UserContext from "./UserContext";
import FullscreenSkeleton from "../components/FullscreenSkeleton";
import { Features, moduleToestand } from "../utils/frontend-config";
import { useFrontendConfig } from "./FrontendConfigContext";
import useModuleQuery from "../hooks/useModuleQuery";

type Themes =
  GetOpenProductHoofdThemasByProductenQuery["getOpenProductHoofdThemasByProducten"];

interface AppContextType {
  history: string[];
  features: Features | undefined;
  themes: Themes;
  /** De fout van de themaquery (ADR 0028); het menu blijft dan zonder thema's staan. */
  themesFout?: PortaalFout;
  /** De fout van het ophalen van het aantal ongeopende berichten; de teller blijft dan 0. */
  berichtenFout?: PortaalFout;
  messagesCount: number;
  refetchThemes: () => void;
  refetchMessages: () => void;
}

const AppContext = createContext<AppContextType>({} as AppContextType);

interface MessagesProviderProps {
  children: ReactNode;
}

export const AppProvider = ({ children }: MessagesProviderProps) => {
  const location = useLocation();
  const navType = useNavigationType();
  const [firstLoad, setFirstLoad] = useState(true);
  const { features } = useFrontendConfig();
  const { initNavigationItems, updateNavigationItems } =
    useContext(RouterContext);
  const { isLoading: loadingUser, isPersoon } = useContext(UserContext);

  const history = useMemo<string[]>(() => {
    const stored = JSON.parse(
      // eslint-disable-next-line no-restricted-properties -- navigatiegeschiedenis (alleen paden) voor de terug-link; geen sessie- of persoonsgegeven, en hij mag een herlaad overleven.
      localStorage.getItem("history") || "[]",
    ) as string[];

    if (navType === "POP" || location.key === "default") return stored;

    const newHistory = stored
      .filter((item) => item !== location.pathname)
      .slice(0, 1);
    newHistory.unshift(location.pathname);

    return newHistory;
  }, [location.pathname, location.key, navType]);

  // Een query van een module draait alleen als de module aan staat en zijn noodrem (de ops-flag) niet is gezet.
  const themasAan =
    !!features?.toggles.openProductEnabled &&
    moduleToestand(features, "openproduct").enabled;
  const berichtenAan =
    !!features?.toggles.messageCountEnabled &&
    moduleToestand(features, "berichten").enabled;

  const {
    loading: loadingThemes,
    refetch: refetchThemes,
    data: themesData,
    fout: themesFout,
  } = useModuleQuery(
    "openproduct",
    GetOpenProductHoofdThemasByProductenDocument,
    { skip: !themasAan },
  );

  const themes: Themes = useMemo(
    () => themesData?.getOpenProductHoofdThemasByProducten ?? [],
    [themesData],
  );

  useEffect(() => {
    const activeThemes = themes.map((theme) => stringToSlug(theme.naam));

    const newNavigationItems = initNavigationItems.map((group) =>
      group.filter(
        (item) =>
          (!item.themeSlug || activeThemes.includes(item.themeSlug)) &&
          (!item.module || moduleToestand(features, item.module).enabled) &&
          (!item.alleenBurger || isPersoon),
      ),
    );

    updateNavigationItems(newNavigationItems);
  }, [features, initNavigationItems, isPersoon, themes, updateNavigationItems]);

  const {
    refetch: refetchMessages,
    data: messagesData,
    fout: berichtenFout,
  } = useModuleQuery("berichten", GetUnopenedBerichtenCountDocument, {
    pollInterval: features?.properties?.messageCountPollingInterval || 30000,
    fetchPolicy: "cache-and-network",
    skip: !berichtenAan,
    // De poll doet de SPA uit zichzelf: de backend telt hem niet als activiteit van de burger en laat de sessie dus verlopen.
    context: { headers: { [ACHTERGROND_HEADER]: "1" } },
    skipPollAttempt: () => {
      return !document.hasFocus();
    },
  });

  const messagesCount = useMemo(
    () => messagesData?.getUnopenedBerichtenCount || 0,
    [messagesData],
  );

  const loading = loadingThemes || loadingUser;

  useEffect(() => {
    // eslint-disable-next-line no-restricted-properties -- zie hierboven: alleen paden voor de terug-link.
    localStorage.setItem("history", JSON.stringify(history));
  }, [history]);

  useEffect(() => {
    if (loading || !firstLoad) return;
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setFirstLoad(false);
  }, [loading, firstLoad]);

  if (loading || firstLoad) return <FullscreenSkeleton />;

  return (
    <AppContext.Provider
      value={{
        history,
        features,
        themes,
        themesFout,
        berichtenFout,
        messagesCount,
        refetchThemes,
        refetchMessages,
      }}
    >
      {children}
    </AppContext.Provider>
  );
};

export default AppContext;
