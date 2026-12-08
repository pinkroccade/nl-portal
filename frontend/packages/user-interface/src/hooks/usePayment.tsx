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
  DoDirectPaymentDocument,
  PortaalFout,
  vertaalFout,
} from "@nl-portal/nl-portal-api";
import { useMutation } from "@apollo/client/react";
import { useContext, useState } from "react";
import { LocaleContext } from "@nl-portal/nl-portal-localization";
import { veiligeExterneUrl } from "../utils/externe-url";

// -- Variables for the Worldline Direct payment request:
// amount, required, The amount to be paid (float).
// identifier, required, The identifier of the merchant. Can be found in product eigenschappen or in the taak pspid.
// orderId, required, The unique order id. This id will be used to identify the payment in the Worldline system.
// reference, required, The reference of the payment. This reference will be shown on the bank statement of the payer.
// langId: The language id of the payment page. This id should be in the format of nl_NL.
// returnUrl: The url to redirect to after a successful payment.

interface PaymentRequestPayload {
  amount: number;
  identifier: string;
  orderId: string;
  reference: string;
  title?: string;
  returnUrl?: string;
}

const usePayment = () => {
  const [loading, setLoading] = useState(false);
  // Een mislukte betaling blijft niet alleen in de console hangen maar wordt getoond (ADR 0028).
  const [fout, setFout] = useState<PortaalFout>();
  const [mutateFunction] = useMutation(DoDirectPaymentDocument);
  const { currentLocale } = useContext(LocaleContext);
  const returnUrl = new URL(window.location.href);
  returnUrl.searchParams.set("type", "ogone");

  const startPayment = (paymentRequestPayload: PaymentRequestPayload) => {
    setFout(undefined);
    setLoading(true);
    returnUrl.searchParams.set("category", paymentRequestPayload.identifier);
    // fire-and-forget: success/failure are both already handled via onCompleted/onError below.
    void mutateFunction({
      variables: {
        amount: paymentRequestPayload.amount,
        identifier: paymentRequestPayload.identifier,
        orderId: paymentRequestPayload.orderId,
        reference: paymentRequestPayload.reference,
        langId: currentLocale.replace("-", "_"),
        returnUrl: paymentRequestPayload.returnUrl || returnUrl.href,
      },
      onCompleted: (data) => {
        const url = veiligeExterneUrl(data.doDirectPayment.redirectUrl);
        if (!url) {
          // eslint-disable-next-line no-console -- diagnose voor beheer; de gebruiker ziet de foutmelding (setFout).
          console.error(
            "Betaal-redirectUrl geweigerd: geen veilige externe URL.",
          );
          setLoading(false);
          setFout({ uitkomst: "onverwacht" });
          return;
        }
        window.location.href = url.href;
      },
      onError: (error) => {
        setLoading(false);
        setFout(vertaalFout(error));
      },
    });
  };

  return {
    loading,
    startPayment,
    fout,
  };
};

export default usePayment;
