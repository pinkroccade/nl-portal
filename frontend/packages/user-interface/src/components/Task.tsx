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
import { TaakSoort, TaakV2 } from "@nl-portal/nl-portal-api";
import PortalLink from "./PortalLink";
import { ActionMulti, ActionSingle } from "@gemeente-denhaag/action";
import useTaskUrl from "../hooks/useTaskUrl";
import { ButtonLink } from "@gemeente-denhaag/button-link";
import { ChevronRightIcon } from "@gemeente-denhaag/icons";
import { Button } from "@gemeente-denhaag/button";
import { useLinkClickHandler } from "react-router";
import { FormattedMessage, useIntl } from "react-intl";
import {
  LocaleContext,
  useActionLabels,
} from "@nl-portal/nl-portal-localization";
import { useContext } from "react";
import AppContext from "../contexts/AppContext";
import usePayment from "../hooks/usePayment";
import FoutMelding from "./FoutMelding";

interface Props {
  task: TaakV2;
  openInContext?: boolean;
}

const Task = ({ task, openInContext }: Props) => {
  const labels = useActionLabels();
  const { currentLocale } = useContext(LocaleContext);
  const { features } = useContext(AppContext);
  const { startPayment, loading, fout } = usePayment();
  const betalenBeschikbaar =
    features?.modules?.["payment-direct"]?.enabled === true;
  const taskUrl = useTaskUrl(task, openInContext) ?? "";
  const handleClick = useLinkClickHandler(taskUrl);
  const intl = useIntl();

  const verloopDatum = task.verloopdatum ?? undefined;

  if (openInContext && task.koppeling) {
    return (
      <ActionSingle
        relativeDate
        labels={labels}
        dateTime={verloopDatum}
        locale={currentLocale}
        link={taskUrl}
        Link={PortalLink}
      >
        {task.titel}
      </ActionSingle>
    );
  }

  const createActions = () => {
    switch (task.soort) {
      case TaakSoort.Portaalformulier: {
        return (
          <ButtonLink href={taskUrl} onClick={handleClick}>
            <FormattedMessage id="task.portaalformulier.button" />
          </ButtonLink>
        );
      }
      case TaakSoort.Url: {
        const urlLinkLabel = `${intl.formatMessage({ id: "task.url.button" })} ${intl.formatMessage({ id: "task.url.nieuwVenster" })}`;
        return (
          <ButtonLink
            href={taskUrl}
            target="_blank"
            rel="noopener noreferrer"
            aria-label={urlLinkLabel}
          >
            <FormattedMessage id="task.url.button" />
            <ChevronRightIcon aria-hidden="true" />
          </ButtonLink>
        );
      }
      case TaakSoort.Ogonebetaling:
        if (!betalenBeschikbaar) {
          return (
            <span>
              <FormattedMessage id="task.ogonebetaling.niet-beschikbaar" />
            </span>
          );
        }
        if (task.ogonebetaling) {
          const paymentRequestPayload = {
            amount: task.ogonebetaling.bedrag,
            identifier: task.ogonebetaling.pspid,
            orderId: task.id,
            reference: task.ogonebetaling.betaalkenmerk,
            title: task.titel,
          };

          return (
            <>
              <Button
                onClick={() => startPayment(paymentRequestPayload)}
                disabled={loading}
              >
                <FormattedMessage id="task.ogonebetaling.button" />
              </Button>
              {fout && <FoutMelding fout={fout} />}
            </>
          );
        }
    }
  };

  return (
    <ActionMulti
      relativeDate
      labels={labels}
      dateTime={verloopDatum}
      locale={currentLocale}
      actions={createActions()}
    >
      {task.titel}
    </ActionMulti>
  );
};

export default Task;
