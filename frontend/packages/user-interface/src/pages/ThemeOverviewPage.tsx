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
import { useIntl } from "react-intl";
import ModuleList from "../components/ModuleList";
import Case from "../components/Case";
import Task from "../components/Task";
import PageGrid from "../components/PageGrid";
import PageHeader from "../components/PageHeader";
import {
  OpenProductThema,
  GetOpenProductThemaTakenDocument,
  GetOpenProductThemaZakenDocument,
} from "@nl-portal/nl-portal-api";
import useModuleQuery from "../hooks/useModuleQuery";
import { useOutletContext } from "react-router";
import { RouterOutletContext } from "../interfaces/router-outlet-context";
import { caseHeight } from "../constants/skeleton";
import { TaakV2, Zaak, zaakLijstSleutel } from "@nl-portal/nl-portal-api";
import AppContext from "../contexts/AppContext";
import { use } from "react";
import { stringToSlug } from "../utils/string-to-slug";
import { ProductFetchList } from "../components/ProductFetchList";
import { ProductSettings } from "../interfaces/product-types";

interface Props {
  slug: string;
  fetchTasksLength?: number;
  fetchCasesLength?: number;
  productenSettings: ProductSettings[];
  children?: ((theme: OpenProductThema) => React.ReactNode) | React.ReactNode;
}

const ThemeOverviewPage = ({
  slug,
  fetchTasksLength = 5,
  fetchCasesLength = 4,
  productenSettings,
  children,
}: Props) => {
  const intl = useIntl();
  const { themes } = use(AppContext);
  const theme = themes.find(
    (theme) => stringToSlug(theme.naam) === stringToSlug(slug),
  ) as OpenProductThema;

  const { paths } = useOutletContext<RouterOutletContext>();
  const {
    data: takenData,
    loading: takenLoading,
    fout: takenFout,
  } = useModuleQuery("openproduct", GetOpenProductThemaTakenDocument, {
    variables: {
      id: theme?.uuid,
      pageSize: fetchTasksLength,
    },
  });
  const {
    data: zakenData,
    loading: zakenLoading,
    fout: zakenFout,
  } = useModuleQuery("openproduct", GetOpenProductThemaZakenDocument, {
    variables: {
      id: theme?.uuid,
      pageSize: fetchCasesLength,
    },
  });

  const loading = takenLoading || zakenLoading;
  const taken = (takenData?.getOpenProductThemaTaken as TaakV2[]) ?? [];
  const zaken = (zakenData?.getOpenProductThemaZaken as Zaak[]) ?? [];

  return (
    <PageGrid>
      <PageHeader title={intl.formatMessage({ id: `pageTitles.${slug}` })} />
      {Boolean(fetchTasksLength) && (
        <ModuleList
          loading={loading}
          fout={takenFout}
          showEmpty={false}
          items={taken}
          renderItem={(task) => (
            <Task key={task.id} task={task} openInContext={true} />
          )}
          title={intl.formatMessage({ id: "tasksList.title" })}
          subTitle={intl.formatMessage({ id: "tasksList.viewAll" })}
          href={paths.tasks}
          emptyMessage={intl.formatMessage({ id: "tasksList.empty" })}
        />
      )}
      {Boolean(fetchCasesLength) && (
        <ModuleList
          loading={loading}
          fout={zakenFout}
          showEmpty={false}
          items={zaken}
          renderItem={(cs) => (
            <Case key={zaakLijstSleutel(cs)} cs={cs} listView={false} />
          )}
          title={intl.formatMessage({ id: "casesList.title" })}
          // Het voorbeeld toont de nieuwste zaken; is het vol, dan kunnen er meer zijn en verwijst de kop naar de volledige lijst (P-17).
          subTitle={
            zaken.length >= fetchCasesLength
              ? intl.formatMessage({ id: "casesList.viewAllZonderAantal" })
              : undefined
          }
          href={paths.cases}
          emptyMessage={intl.formatMessage({ id: "casesList.empty" })}
          layout="raster"
          skeleton={{ aantal: 2, hoogte: caseHeight }}
        />
      )}
      {productenSettings.map((productSettings) => (
        <ProductFetchList
          key={productSettings.titleTranslationId}
          slug={slug}
          productTypeSlug={productSettings.productTypeSlug}
          productLength={5}
          pagination={false}
          {...productSettings}
        />
      ))}
      {children instanceof Function ? children(theme) : children}
    </PageGrid>
  );
};

export default ThemeOverviewPage;
