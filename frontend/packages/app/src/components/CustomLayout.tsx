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
  AppContext,
  footerGegevens,
  Layout,
  PortalLink,
} from "@nl-portal/nl-portal-user-interface";
import { paths } from "../constants/paths";
import { useIntl } from "react-intl";
import { useContext } from "react";
import { HeaderLogo } from "./HeaderLogo.tsx";

const CustomLayout = () => {
  const intl = useIntl();
  const { features } = useContext(AppContext);
  const logoUrl = features?.theme.logo;

  const logo = {
    href: paths.overview,
    children: logoUrl ? <img src={logoUrl} alt="" /> : <HeaderLogo />,
    "aria-label": intl.formatMessage({ id: "app.appName" }),
    Link: PortalLink,
  };

  const gegevens = footerGegevens(intl, features?.theme.footer);
  const heeftFooter = gegevens.legalData?.length || gegevens.contactData;

  return (
    <Layout
      paths={paths}
      footerData={heeftFooter ? gegevens : undefined}
      headerLogo={logo}
    />
  );
};

export default CustomLayout;
