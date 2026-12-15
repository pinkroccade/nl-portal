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
import { AnchorHTMLAttributes, useCallback, useContext, useMemo } from "react";
import {
  Header as HeaderComponent,
  HeaderProps as HeaderComponentProps,
} from "@gemeente-denhaag/header";
import { LocaleContext } from "@nl-portal/nl-portal-localization";
import { UIMatch, useMatches } from "react-router";
import { useIntl } from "react-intl";
import { useLogout } from "@nl-portal/nl-portal-authentication";
import AppContext from "../contexts/AppContext";
import { useFrontendConfig } from "../contexts/FrontendConfigContext";
import PortalLink from "./PortalLink";
import RouterContext from "../contexts/RouterContext";
import UserContext from "../contexts/UserContext";
import { Paths } from "../interfaces/paths";

type HeaderProps = {
  logo?: AnchorHTMLAttributes<HTMLAnchorElement>;
  paths: Paths;
};

const Header = ({ logo, paths }: HeaderProps) => {
  const { logout } = useLogout();
  const { currentLocale, setCurrentLocale, supportedLocales } =
    useContext(LocaleContext);
  const { messagesCount } = useContext(AppContext);
  const { navigationItems } = useContext(RouterContext);
  const { username, usernameVolmacht } = useContext(UserContext);
  const { features } = useFrontendConfig();
  const intl = useIntl();
  // De titel boven het kruimelpad is van de tenant (thematitel), met de applicatienaam als terugval.
  const portaalTitel =
    features?.theme?.title || intl.formatMessage({ id: "app.appName" });

  const matches = useMatches() as UIMatch<unknown, { label?: string }>[];
  const breadcrumbs = useMemo(() => {
    const list = matches
      .filter((item) => {
        const array = item.id?.split("-");
        return (
          (array?.length === 1 || array?.[array.length - 1] !== "0") &&
          item.handle?.label
        );
      })
      .map((item) => {
        return {
          href: item.pathname,
          label: intl.formatMessage({
            id: item.handle?.label,
          }),
        };
      });
    return { navigationPath: list, Link: PortalLink, title: portaalTitel };
  }, [matches, intl, portaalTitel]);

  const languages = useMemo(
    () =>
      supportedLocales.map((language) => {
        const labelKey = `language-switcher.fullname.${language}`;
        const label = intl.formatMessage({ id: labelKey });
        const active = language === currentLocale;

        return { id: language, label, active };
      }),
    [supportedLocales, currentLocale, intl],
  );

  const handleLanguageChange = useCallback(
    (language: string) => {
      setCurrentLocale(language);
    },
    [setCurrentLocale],
  );

  const languageSwitcherMenu = useMemo(
    () => ({
      currentLanguageLabel: intl.formatMessage({
        id: `language-switcher.shortname.${currentLocale}`,
      }),
      languageSwitcherProps: {
        variant: "button" as "button" | "link",
        label: intl.formatMessage({ id: "language-switcher.title" }),
        languages,
        onLanguageChange: handleLanguageChange,
      },
    }),
    [currentLocale, languages, intl, handleLanguageChange],
  );

  const mijnDenHaagMenu = useMemo(
    () => ({
      label: intl.formatMessage({ id: "app.appName" }),
      navigation: navigationItems.flat().map((item) => {
        const navItem = {
          label: intl.formatMessage({
            id: `pageTitles.${item.titleTranslationKey}`,
          }),
          href: item.path,
        };
        if (item.hasMessagesCount) {
          return { badgeCounter: messagesCount, ...navItem };
        }
        return navItem;
      }),
    }),
    [navigationItems, intl, messagesCount],
  );

  const mijnDenHaagMobileMenu = useMemo(
    () => ({
      defaultExpanded: true,
      navigation: navigationItems.flat().map((item) => {
        const navItem = {
          label: intl.formatMessage({
            id: `pageTitles.${item.titleTranslationKey}`,
          }),
          href: item.path,
          icon: item.icon,
        };
        if (item.hasMessagesCount) {
          return { badgeCounter: messagesCount, ...navItem };
        }
        return navItem;
      }),
    }),
    [navigationItems, intl, messagesCount],
  );

  const welcomeLabel = intl.formatMessage({ id: "menu.welcome" });
  const logoutLabel = intl.formatMessage({ id: "menu.logout" });
  const menuOpenLabel = intl.formatMessage({ id: "menu.menu-open-button" });
  const menuCloseLabel = intl.formatMessage({ id: "menu.menu-close-button" });
  const authorisedLoginLabel = intl.formatMessage({
    id: "menu.authorized-login-label",
  });

  const headerProps: HeaderComponentProps = {
    userprofileMenu: {
      label: (
        <>
          {welcomeLabel} <span translate="no">{username}</span>
        </>
      ),
      authorisedLoginLabel: usernameVolmacht ? (
        <>
          {authorisedLoginLabel} <span translate="no">{usernameVolmacht}</span>
        </>
      ) : null,
      CustomLink: PortalLink,
      navigationGroups: [mijnDenHaagMenu],
    },
    logoutButton: {
      label: logoutLabel,
      onLogoutClick: () => logout(),
    },
    mobileMenu: {
      openLabel: menuOpenLabel,
      closeLabel: menuCloseLabel,
      navigation: [mijnDenHaagMobileMenu],
      Link: PortalLink,
    },
    userButton: {
      href: paths.account,
      CustomLink: PortalLink,
    },
  };

  return (
    <HeaderComponent
      {...headerProps}
      logo={logo}
      languageSwitcherMenu={languageSwitcherMenu}
      breadcrumbs={breadcrumbs}
    />
  );
};

export default Header;
