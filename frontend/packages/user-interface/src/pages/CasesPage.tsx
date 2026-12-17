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
import { zaakLijstSleutel } from "@nl-portal/nl-portal-api";
import { useOutletContext } from "react-router";
import { RouterOutletContext } from "../interfaces/router-outlet-context";
import { caseHeight, listViewHeight } from "../constants/skeleton";
import PageGrid from "../components/PageGrid";
import SearchForm from "../components/SearchForm";
import { ZAKEN_ONVOLLEDIG } from "../utils/zaken-onvolledig";
import useZakenLijst, { type ZakenLijstDeel } from "../hooks/useZakenLijst";

const CasesPage = () => {
  const intl = useIntl();
  const {
    lopend,
    afgerond,
    isPending,
    handleFormSubmit,
    onTabChange,
    onPageChange,
  } = useZakenLijst();
  const { paths } = useOutletContext<RouterOutletContext>();
  const subTitle = (totalAmount?: number) =>
    totalAmount
      ? intl.formatMessage({ id: "casesList.viewAll" }, { total: totalAmount })
      : undefined;
  const isListView = ({ totalElements }: ZakenLijstDeel) =>
    Boolean(totalElements && totalElements > 8);
  const lopendListView = isListView(lopend);
  const afgerondListView = isListView(afgerond);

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
                  loading={isPending || lopend.loading}
                  fout={lopend.fout}
                  onvolledig={lopend.onvolledig}
                  onOpnieuw={lopend.refetch}
                  onvolledigBerichten={ZAKEN_ONVOLLEDIG}
                  items={lopend.content}
                  renderItem={(cs) => (
                    <Case
                      key={zaakLijstSleutel(cs)}
                      cs={cs}
                      listView={lopendListView}
                    />
                  )}
                  emptyMessage={intl.formatMessage({ id: "casesList.empty" })}
                  subTitle={subTitle(lopend.totalElements)}
                  href={paths.cases}
                  layout={lopendListView ? "lijst" : "raster"}
                  skeleton={
                    lopendListView
                      ? { aantal: 5, hoogte: listViewHeight }
                      : { aantal: 2, hoogte: caseHeight }
                  }
                  pagination={{
                    index: lopend.index,
                    indexLimit:
                      !isPending && lopend.totalPages
                        ? lopend.totalPages - 1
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
                  loading={isPending || afgerond.loading}
                  fout={afgerond.fout}
                  onvolledig={afgerond.onvolledig}
                  onOpnieuw={afgerond.refetch}
                  onvolledigBerichten={ZAKEN_ONVOLLEDIG}
                  items={afgerond.content}
                  renderItem={(cs) => (
                    <Case
                      key={zaakLijstSleutel(cs)}
                      cs={cs}
                      listView={afgerondListView}
                    />
                  )}
                  emptyMessage={intl.formatMessage({ id: "casesList.empty" })}
                  subTitle={subTitle(afgerond.totalElements)}
                  href={paths.cases}
                  layout={afgerondListView ? "lijst" : "raster"}
                  skeleton={
                    afgerondListView
                      ? { aantal: 5, hoogte: listViewHeight }
                      : { aantal: 2, hoogte: caseHeight }
                  }
                  pagination={{
                    index: afgerond.index,
                    indexLimit:
                      !isPending && afgerond.totalPages
                        ? afgerond.totalPages - 1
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
