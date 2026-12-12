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
import { Tabs } from "@gemeente-denhaag/tab";
import { FormattedMessage, useIntl } from "react-intl";
import ModuleList from "../components/ModuleList";
import Case from "../components/Case";
import styles from "./CasesPage.module.scss";
import PageHeader from "../components/PageHeader";
import {
  Zaak,
  GetZakenDocument,
  zaakLijstSleutel,
} from "@nl-portal/nl-portal-api";
import useModuleQuery from "../hooks/useModuleQuery";
import { useOutletContext } from "react-router";
import { RouterOutletContext } from "../interfaces/router-outlet-context";
import { caseHeight, listViewHeight } from "../constants/skeleton";
import PageGrid from "../components/PageGrid";
import SearchForm from "../components/SearchForm";
import { useContext, useState, useTransition } from "react";
import AppContext from "../contexts/AppContext";

const CasesPage = () => {
  const intl = useIntl();
  const { features } = useContext(AppContext);
  const fetchCasesLength = 10;
  const [currentTab, setCurrentTab] = useState(0);
  const [searchValue, setSearchValue] = useState("");
  const [openIndex, setOpenIndex] = useState(0);
  const [closedIndex, setClosedIndex] = useState(0);
  const [isPending, startTransition] = useTransition();
  const {
    data: openData,
    loading: openLoading,
    fout: openFout,
    refetch: openRefetch,
  } = useModuleQuery("zaken", GetZakenDocument, {
    variables: {
      isOpen: true,
      pageSize: fetchCasesLength,
    },
  });
  const {
    data: closedData,
    loading: closedLoading,
    fout: closedFout,
    refetch: closedRefetch,
  } = useModuleQuery("zaken", GetZakenDocument, {
    variables: {
      isOpen: false,
      pageSize: fetchCasesLength,
    },
  });

  const openCases = openData?.getZaken.content as Zaak[] | undefined;
  const closedCases = closedData?.getZaken.content as Zaak[] | undefined;
  const { paths } = useOutletContext<RouterOutletContext>();
  const subTitle = (totalAmount?: number) =>
    totalAmount
      ? intl.formatMessage({ id: "casesList.viewAll" }, { total: totalAmount })
      : undefined;
  const openListView = Boolean(
    openData?.getZaken.totalElements && openData.getZaken.totalElements > 8,
  );
  const closedListView = Boolean(
    closedData?.getZaken.totalElements && closedData.getZaken.totalElements > 8,
  );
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

  return (
    <PageGrid className={styles.cases} variant="medium">
      <PageHeader
        title={<FormattedMessage id="pageTitles.cases" />}
      ></PageHeader>
      <SearchForm
        translationId="cases"
        totalElements={null}
        onSubmit={handleFormSubmit}
      />
      <div>
        <Tabs
          onChange={onTabChange}
          tabData={[
            {
              label: intl.formatMessage({ id: "titles.currentCases" }),
              panelContent: (
                <ModuleList
                  loading={isPending || openLoading}
                  fout={openFout}
                  items={openCases}
                  renderItem={(cs) => (
                    <Case
                      key={zaakLijstSleutel(cs)}
                      cs={cs}
                      listView={openListView}
                    />
                  )}
                  emptyMessage={intl.formatMessage({ id: "casesList.empty" })}
                  subTitle={subTitle(openData?.getZaken.totalElements)}
                  href={paths.cases}
                  layout={openListView ? "lijst" : "raster"}
                  skeleton={
                    openListView
                      ? { aantal: 5, hoogte: listViewHeight }
                      : { aantal: 2, hoogte: caseHeight }
                  }
                  pagination={{
                    index: openIndex,
                    indexLimit:
                      !isPending && openData?.getZaken.totalPages
                        ? openData?.getZaken.totalPages - 1
                        : undefined,
                    onChange: onPageChange,
                  }}
                />
              ),
            },
            {
              label: intl.formatMessage({ id: "titles.completedCases" }),
              panelContent: (
                <ModuleList
                  loading={isPending || closedLoading}
                  fout={closedFout}
                  items={closedCases}
                  renderItem={(cs) => (
                    <Case
                      key={zaakLijstSleutel(cs)}
                      cs={cs}
                      listView={closedListView}
                    />
                  )}
                  emptyMessage={intl.formatMessage({ id: "casesList.empty" })}
                  subTitle={subTitle(closedData?.getZaken.totalElements)}
                  href={paths.cases}
                  layout={closedListView ? "lijst" : "raster"}
                  skeleton={
                    closedListView
                      ? { aantal: 5, hoogte: listViewHeight }
                      : { aantal: 2, hoogte: caseHeight }
                  }
                  pagination={{
                    index: closedIndex,
                    indexLimit:
                      !isPending && closedData?.getZaken.totalPages
                        ? closedData?.getZaken.totalPages - 1
                        : undefined,
                    onChange: onPageChange,
                  }}
                />
              ),
            },
          ]}
        />
      </div>
    </PageGrid>
  );
};

export default CasesPage;
