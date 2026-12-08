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
import DecisionsList, { Decisions } from "./DecisionsList";
import { useLazyQuery } from "@apollo/client/react";
import { useState } from "react";
import {
  GetOpenProductActiePrefillDocument,
  PortaalFout,
  vertaalFout,
} from "@nl-portal/nl-portal-api";
import FoutMelding from "./FoutMelding";
import { veiligeExterneUrl } from "../utils/externe-url";

interface Props {
  loading: boolean;
  titleTranslationId?: string | null;
  productId: string;
  decisions?: Decisions[];
}

const ProductDecisionsList = ({
  loading,
  titleTranslationId = "decisionsList.title",
  productId,
  decisions,
}: Props) => {
  const [fetchPrefill] = useLazyQuery(GetOpenProductActiePrefillDocument);
  // Een mislukte prefill blijft niet in de console hangen maar wordt getoond (ADR 0028).
  const [fout, setFout] = useState<PortaalFout>();

  const handlePrefillClick = (key: string) => {
    setFout(undefined);
    fetchPrefill({
      variables: {
        naam: key,
        productId: productId,
      },
    })
      .then((result) => {
        const data = result?.data;
        const prefill = data?.getOpenProductActiePrefill;
        const url = veiligeExterneUrl(prefill?.formulierUrl ?? "", {
          initial_data_reference: String(prefill?.objectId ?? ""),
        });
        if (!url) {
          // eslint-disable-next-line no-console -- diagnose voor beheer; de gebruiker ziet de foutmelding (setFout).
          console.error(
            "Prefill-formulierURL geweigerd: geen veilige externe URL.",
          );
          setFout({ uitkomst: "onverwacht" });
          return;
        }
        window.location.href = url.href;
      })
      .catch((error) => {
        setFout(vertaalFout(error));
      });
  };

  return (
    <>
      <DecisionsList
        loading={loading}
        titleTranslationId={titleTranslationId}
        decisions={decisions}
        onPrefillClick={handlePrefillClick}
      />
      {fout && <FoutMelding fout={fout} />}
    </>
  );
};

export default ProductDecisionsList;
