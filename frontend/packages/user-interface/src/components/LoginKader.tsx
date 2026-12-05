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
import type { ReactNode } from "react";
import { Header } from "@gemeente-denhaag/header";
import { Footer } from "@gemeente-denhaag/footer";
import { useIntl } from "react-intl";
import { useFrontendConfig } from "../contexts/FrontendConfigContext";

/**
 * Kop en voet voor de publieke inlogpagina, volgens de Den Haag-componenten (Header, en Footer met alleen de juridische
 * links). De pagina staat buiten de router en buiten de ingelogde layout: de kop heeft daarom geen kruimelpad, taalkeuze of
 * gebruikersmenu, en het logo is een gewone link naar de startpagina. Het logo van de tenant (uit de frontendconfiguratie)
 * gaat voor; `logo` is de terugval als de tenant er geen heeft.
 */
export const LoginKop = ({ logo }: { logo: ReactNode }) => {
  const intl = useIntl();
  const tenantLogo = useFrontendConfig().features?.theme.logo;
  return (
    <Header
      logo={{
        href: "/",
        children: tenantLogo ? <img src={tenantLogo} alt="" /> : logo,
        "aria-label": intl.formatMessage({ id: "app.appName" }),
      }}
    />
  );
};

const JURIDISCH = [
  "privacy",
  "voorwaarden",
  "proclaimer",
  "toegankelijkheid",
  "cookies",
] as const;

export const LoginVoet = () => {
  const intl = useIntl();
  const legalData = JURIDISCH.map((sleutel) => ({
    label: intl.formatMessage({ id: `footer.legal.${sleutel}` }),
    href: intl.formatMessage({ id: `footer.legal.${sleutel}.url` }),
  }));
  return <Footer legalData={legalData} />;
};
