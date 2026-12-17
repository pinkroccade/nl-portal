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
import { Alert } from "@gemeente-denhaag/alert";
import { FormattedMessage, useIntl } from "react-intl";
import ModuleList from "../components/ModuleList";
import Case from "../components/Case";
import Task from "../components/Task";
import Product from "../components/Product";
import PageHeader from "../components/PageHeader";
import {
  TaakV2,
  Zaak,
  GetTakenV2Document,
  GetZakenDocument,
  GetOpenProductenDocument,
  OpenProductProduct,
  zaakLijstSleutel,
} from "@nl-portal/nl-portal-api";
import useModuleQuery from "../hooks/useModuleQuery";
import {
  ZAKEN_ONVOLLEDIG,
  onvolledigUitZaken,
} from "../utils/zaken-onvolledig";
import PageGrid from "../components/PageGrid";
import { Paragraph } from "@utrecht/component-library-react";
import { ReactNode, useContext } from "react";
import UserContext from "../contexts/UserContext";
import { RouterOutletContext } from "../interfaces/router-outlet-context";
import { useNavigate, useOutletContext } from "react-router";
import AppContext from "../contexts/AppContext";
import useModule from "../hooks/useModule";
import ModuleGate from "../components/ModuleGate";
import SectieFoutgrens from "../components/SectieFoutgrens";
import { DEFAULT_LOCALES } from "@nl-portal/nl-portal-localization";
import QuickLinks from "../components/QuickLinks";
import { caseHeight } from "../constants/skeleton";

interface OverviewPageProps {
  showNoEmailAlert?: boolean;
  fetchTasksLength?: number;
  children?: ReactNode;
}

const OverviewPage = ({
  showNoEmailAlert = false,
  fetchTasksLength: gevraagdeTaken = 5,
  children,
}: OverviewPageProps) => {
  const intl = useIntl();
  const { features } = useContext(AppContext);
  // Een query van een module draait alleen als de module aan staat (zie ook ModuleGate om de sectie).
  const taken = useModule("taak");
  const zaken = useModule("zaken");
  const fetchTasksLength = taken.enabled ? gevraagdeTaken : 0;
  const gevraagdeZaken =
    features?.properties.overviewCurrentCasesPreviewLength ?? 4;
  const fetchCasesLength = zaken.enabled ? gevraagdeZaken : 0;
  const fetchProductsLength = features?.toggles.openProductEnabled ? 5 : 0;
  const { username, usernameVolmacht, isVolmacht, contact } =
    useContext(UserContext);
  const {
    data: tasksData,
    loading: tasksLoading,
    fout: tasksFout,
  } = useModuleQuery("taak", GetTakenV2Document, {
    variables: { pageSize: fetchTasksLength },
    skip: !fetchTasksLength,
  });
  const {
    data: casesData,
    loading: casesLoading,
    fout: casesFout,
    onvolledig: casesOnvolledig,
    refetch: casesRefetch,
  } = useModuleQuery("zaken", GetZakenDocument, {
    onvolledig: onvolledigUitZaken,
    variables: { pageSize: fetchCasesLength },
    skip: !fetchCasesLength,
  });
  const {
    data: productsData,
    loading: productsLoading,
    fout: productsFout,
  } = useModuleQuery("openproduct", GetOpenProductenDocument, {
    variables: { pageSize: fetchProductsLength },
    skip: !fetchProductsLength,
  });
  const { paths } = useOutletContext<RouterOutletContext>();
  const navigate = useNavigate();

  const loading = tasksLoading || casesLoading || productsLoading;
  const tasks = tasksData?.getTakenV2.content as TaakV2[] | undefined;
  const cases = casesData?.getZaken.content as Zaak[] | undefined;
  const products = productsData?.getOpenProducten?.content as
    OpenProductProduct[] | undefined;
  // Het totaal in de ondertitel staat er alleen als er meer is dan de voorvertoning laat zien.
  const meerLink = (
    id: string,
    totaal: number | undefined,
    voorvertoning: number,
  ) =>
    totaal && totaal > voorvertoning
      ? intl.formatMessage({ id }, { total: totaal })
      : undefined;
  // Het totaal is bij een onvolledige lijst een bovengrens of onbekend: dan staat er geen getal (P-17).
  const zakenTotaal = casesData?.getZaken.totalElements ?? 0;
  const zakenMeerLink = casesOnvolledig
    ? zakenTotaal > fetchCasesLength
      ? intl.formatMessage({ id: "casesList.viewAllZonderAantal" })
      : undefined
    : meerLink("casesList.viewAll", zakenTotaal, fetchCasesLength);
  const emailadres = contact?.getUserDigitaleAdressen?.find(
    (a) => a.type === "EMAIL",
  );

  return (
    <PageGrid>
      {features?.toggles.overviewMaintenanceAlertEnabled && (
        <Alert
          variant="warning"
          title={
            intl.locale === DEFAULT_LOCALES.ENGLISH
              ? features.properties.overviewMaintenanceAlertTitleEn
              : features.properties.overviewMaintenanceAlertTitleNl
          }
          text={
            <Paragraph>
              {intl.locale === DEFAULT_LOCALES.ENGLISH
                ? features.properties.overviewMaintenanceAlertTextEn
                : features.properties.overviewMaintenanceAlertTextNl}
            </Paragraph>
          }
        />
      )}
      {showNoEmailAlert && contact && !emailadres?.waarde && (
        <Alert
          title={<FormattedMessage id="overviewpage.noEmail.title" />}
          text={
            <Paragraph>
              <FormattedMessage id="overviewpage.noEmail.text" />
            </Paragraph>
          }
          variant="warning"
          action={{
            buttonText: intl.formatMessage({
              id: "overviewpage.noEmail.text.button",
            }),
            onClick: () => navigate(paths.changeContactInfo("email")),
          }}
        />
      )}
      {contact &&
        emailadres?.waarde &&
        emailadres?.verificatieNeeded &&
        !emailadres?.verificatieDatum && (
          <Alert
            title={<FormattedMessage id="overviewpage.noEmailVerified.title" />}
            text={
              <Paragraph>
                <FormattedMessage id="overviewpage.noEmailVerified.text" />
              </Paragraph>
            }
            variant="warning"
            action={{
              buttonText: intl.formatMessage({
                id: "overviewpage.noEmailVerified.text.button",
              }),
              onClick: () => navigate(paths.changeContactInfo("email")),
            }}
          />
        )}
      {features?.toggles.overviewIntroEnabled && (
        <PageHeader
          title={
            <>
              <FormattedMessage id="overviewpage.title" />{" "}
              <span translate="no">{username}</span>
            </>
          }
          subTitle={
            isVolmacht && (
              <>
                <FormattedMessage id="overview.subTitle" />{" "}
                <span translate="no">{usernameVolmacht}</span>
              </>
            )
          }
        >
          <Paragraph>
            <FormattedMessage id="overviewpage.paragraph" />
          </Paragraph>
        </PageHeader>
      )}
      {children}
      <QuickLinks />
      {Boolean(gevraagdeTaken) && (
        <ModuleGate module="taak">
          <SectieFoutgrens>
            <ModuleList
              loading={loading}
              fout={tasksFout}
              items={tasks}
              renderItem={(task) => (
                <Task key={task.id} task={task} openInContext={true} />
              )}
              title={intl.formatMessage({ id: "tasksList.title" })}
              subTitle={intl.formatMessage({ id: "tasksList.viewAll" })}
              href={paths.tasks}
              emptyMessage={intl.formatMessage({ id: "tasksList.empty" })}
            />
          </SectieFoutgrens>
        </ModuleGate>
      )}
      {Boolean(gevraagdeZaken) && (
        <ModuleGate module="zaken">
          <SectieFoutgrens>
            <ModuleList
              loading={loading}
              fout={casesFout}
              onvolledig={casesOnvolledig}
              onOpnieuw={() => casesRefetch()}
              onvolledigBerichten={ZAKEN_ONVOLLEDIG}
              items={cases}
              renderItem={(cs) => (
                <Case key={zaakLijstSleutel(cs)} cs={cs} listView={false} />
              )}
              title={intl.formatMessage({ id: "overviewpage.casesTitle" })}
              subTitle={zakenMeerLink}
              href={paths.cases}
              emptyMessage={intl.formatMessage({ id: "casesList.empty" })}
              layout="raster"
              skeleton={{ aantal: 2, hoogte: caseHeight }}
            />
          </SectieFoutgrens>
        </ModuleGate>
      )}
      {features?.toggles.openProductEnabled && (
        <ModuleGate module="openproduct">
          <SectieFoutgrens>
            <ModuleList
              loading={loading}
              fout={productsFout}
              items={products}
              renderItem={(product) => (
                <Product key={product.uuid} product={product} />
              )}
              title={intl.formatMessage({ id: "productsList.title" })}
              subTitle={meerLink(
                "productsList.viewAll",
                productsData?.getOpenProducten.totalElements,
                fetchProductsLength,
              )}
              href={paths.products}
              emptyMessage={intl.formatMessage({ id: "productsList.empty" })}
            />
          </SectieFoutgrens>
        </ModuleGate>
      )}
    </PageGrid>
  );
};

export default OverviewPage;
