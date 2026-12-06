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
import { useSession } from "@nl-portal/nl-portal-authentication";
import { createContext, useEffect, useMemo } from "react";
import { getFullName } from "../utils/person-data";
import {
  BrpPersoon,
  GetUserDigitaleAdressenQuery,
  MaatschappelijkeActiviteit,
  GetBedrijfDocument,
  GetPersoonV2Document,
  GetUserDigitaleAdressenDocument,
  PortaalFout,
} from "@nl-portal/nl-portal-api";
import useModuleLazyQuery from "../hooks/useModuleLazyQuery";
import useModuleQuery from "../hooks/useModuleQuery";

export interface UserContextInterface {
  isLoading: boolean;
  isPersoon: boolean;
  isVolmacht: boolean;
  username: string;
  usernameVolmacht: string;
  persoon?: BrpPersoon;
  bedrijf?: MaatschappelijkeActiviteit;
  contact?: GetUserDigitaleAdressenQuery;
  /** De fouten van de drie queries (ADR 0028); de naam blijft dan leeg en de pagina toont de fout waar het gegeven hoort. */
  persoonFout?: PortaalFout;
  bedrijfFout?: PortaalFout;
  contactFout?: PortaalFout;
}

const UserContext = createContext<UserContextInterface>(
  {} as UserContextInterface,
);

export const UserProvider = ({ children }: { children: React.ReactNode }) => {
  // Het type vertegenwoordigde en het namens-veld komen uit het sessie-endpoint, niet uit een token.
  const { isCompany, isProxy } = useSession();

  const isPersoon = !isCompany;
  const isVolmacht = isProxy;

  // Persoon (BRP Haalcentraal) en bedrijf (KvK) hebben nog geen eigen module in de frontendconfiguratie en zijn dus niet te
  // verbergen; de digitale adressen lopen via openklant.
  const {
    laad: loadPersoon,
    loading: persoonLoading,
    data: persoonData,
    fout: persoonFout,
  } = useModuleLazyQuery(undefined, GetPersoonV2Document);
  const {
    laad: loadBedrijf,
    loading: bedrijfLoading,
    data: bedrijfData,
    fout: bedrijfFout,
  } = useModuleLazyQuery(undefined, GetBedrijfDocument);

  const {
    data: contactData,
    loading: contactLoading,
    fout: contactFout,
  } = useModuleQuery("openklant", GetUserDigitaleAdressenDocument);

  const isLoading = persoonLoading || bedrijfLoading || contactLoading;

  useEffect(() => {
    // laad gooit nooit; een fout komt in persoonFout of bedrijfFout.
    if (isCompany) void loadBedrijf({});
    else void loadPersoon({});
  }, [isCompany, loadBedrijf, loadPersoon]);

  const persoonNaam = useMemo(() => {
    const p = persoonData?.getPersoonV2;
    return p?.naam ? getFullName(p.naam) : "";
  }, [persoonData]);

  const bedrijfNaam = useMemo(() => {
    return bedrijfData?.getBedrijf?.naam || "";
  }, [bedrijfData]);

  const username = useMemo(() => {
    return isCompany ? bedrijfNaam : persoonNaam;
  }, [isCompany, bedrijfNaam, persoonNaam]);

  const usernameVolmacht = useMemo(() => {
    if (!isVolmacht) return "";
    return isCompany ? bedrijfNaam : persoonNaam;
  }, [isVolmacht, isCompany, bedrijfNaam, persoonNaam]);

  return (
    <UserContext.Provider
      value={{
        isLoading,
        isPersoon,
        isVolmacht,
        username,
        usernameVolmacht,
        persoon: persoonData?.getPersoonV2 as BrpPersoon | undefined,
        bedrijf: bedrijfData?.getBedrijf as
          MaatschappelijkeActiviteit | undefined,
        contact: contactData,
        persoonFout,
        bedrijfFout,
        contactFout,
      }}
    >
      {children}
    </UserContext.Provider>
  );
};

export default UserContext;
