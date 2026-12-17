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
import { useContext, useState, useTransition } from "react";
import {
  GetZakenDocument,
  type PortaalFout,
  type ZaakLijstItemFragment,
} from "@nl-portal/nl-portal-api";
import type { Onvolledig } from "../utils/onvolledig";
import { onvolledigUitZaken } from "../utils/zaken-onvolledig";
import AppContext from "../contexts/AppContext";
import useModuleQuery from "./useModuleQuery";

const ZAKEN_PER_PAGINA = 10;

/** De lijst van één tabblad (lopend of afgerond) van de zakenlijst, zoals de query hem teruggaf. */
export interface ZakenLijstDeel {
  content: ZaakLijstItemFragment[] | undefined;
  loading: boolean;
  fout?: PortaalFout;
  /** Er is data, maar een of meer bronnen antwoordden niet; een lege lijst is dan nooit "geen zaken". */
  onvolledig?: Onvolledig;
  /** Haalt deze lijst opnieuw op; geeft `false` bij mislukken. */
  refetch: () => Promise<boolean>;
  totalElements: number | undefined;
  totalPages: number | undefined;
  /** De paginaindex die de gebruiker heeft gekozen. */
  index: number;
}

export interface ZakenLijst {
  lopend: ZakenLijstDeel;
  afgerond: ZakenLijstDeel;
  /** Er staat een wissel van tabblad, pagina of zoekterm uit; de lijst toont dan het skelet. */
  isPending: boolean;
  handleFormSubmit: (zoekterm: string) => void;
  onTabChange: (index: number) => void;
  onPageChange: (index: number) => void;
}

/**
 * De toestand van de zakenlijst: de lopende en de afgeronde zaken (elk één pagina), het gekozen tabblad,
 * de zoekterm en de paginakeuze. De hook levert ruwe data; teksten en vormgeving horen bij de pagina.
 */
export const useZakenLijst = (): ZakenLijst => {
  const { features } = useContext(AppContext);
  const [currentTab, setCurrentTab] = useState(0);
  const [searchValue, setSearchValue] = useState("");
  const [openIndex, setOpenIndex] = useState(0);
  const [closedIndex, setClosedIndex] = useState(0);
  const [isPending, startTransition] = useTransition();
  const {
    data: openData,
    loading: openLoading,
    fout: openFout,
    onvolledig: openOnvolledig,
    refetch: openRefetch,
  } = useModuleQuery("zaken", GetZakenDocument, {
    onvolledig: onvolledigUitZaken,
    variables: {
      isOpen: true,
      pageSize: ZAKEN_PER_PAGINA,
    },
  });
  const {
    data: closedData,
    loading: closedLoading,
    fout: closedFout,
    onvolledig: closedOnvolledig,
    refetch: closedRefetch,
  } = useModuleQuery("zaken", GetZakenDocument, {
    onvolledig: onvolledigUitZaken,
    variables: {
      isOpen: false,
      pageSize: ZAKEN_PER_PAGINA,
    },
  });
  const searchParam = features?.toggles.casesPartialSearchEnabled
    ? "identificatieContains"
    : "identificatie";

  const handleFormSubmit = (searchValue: string) => {
    startTransition(async () => {
      const func = currentTab === 0 ? openRefetch : closedRefetch;
      setOpenIndex(0);
      setClosedIndex(0);
      setSearchValue(searchValue);
      await func({ [searchParam]: searchValue, page: undefined });
    });
  };

  const onTabChange = (index: number) => {
    startTransition(async () => {
      const func = index === 0 ? openRefetch : closedRefetch;
      const pageIndex = index === 0 ? openIndex : closedIndex;
      setCurrentTab(index);
      await func({
        [searchParam]: searchValue,
        page: pageIndex + 1,
      });
    });
  };

  const onPageChange = (index: number) => {
    startTransition(async () => {
      const func = currentTab === 0 ? openRefetch : closedRefetch;
      if (!(await func({ page: index + 1 }))) return;
      if (currentTab === 0) setOpenIndex(index);
      if (currentTab === 1) setClosedIndex(index);
    });
  };

  return {
    lopend: {
      content: openData?.getZaken.content,
      loading: openLoading,
      fout: openFout,
      onvolledig: openOnvolledig,
      refetch: () => openRefetch(),
      totalElements: openData?.getZaken.totalElements,
      totalPages: openData?.getZaken.totalPages,
      index: openIndex,
    },
    afgerond: {
      content: closedData?.getZaken.content,
      loading: closedLoading,
      fout: closedFout,
      onvolledig: closedOnvolledig,
      refetch: () => closedRefetch(),
      totalElements: closedData?.getZaken.totalElements,
      totalPages: closedData?.getZaken.totalPages,
      index: closedIndex,
    },
    isPending,
    handleFormSubmit,
    onTabChange,
    onPageChange,
  };
};

export default useZakenLijst;
