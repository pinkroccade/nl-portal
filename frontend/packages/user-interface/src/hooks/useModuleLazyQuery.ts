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
import { useCallback, useState } from "react";
import type { OperationVariables, TypedDocumentNode } from "@apollo/client";
import { useLazyQuery } from "@apollo/client/react";
import { PortaalFout, vertaalFout } from "@nl-portal/nl-portal-api";
import { useFrontendConfig } from "../contexts/FrontendConfigContext";
import { moduleToestand } from "../utils/frontend-config";

export interface ModuleLazyQueryResultaat<
  TData,
  TVariables extends OperationVariables,
> {
  data: TData | undefined;
  loading: boolean;
  /** De fout als een van de vier uitkomsten (ADR 0028). */
  fout?: PortaalFout;
  /** Voert de query uit. Gooit nooit: de uitkomst is `true` bij succes, anders staat de fout in `fout`. */
  laad: (variables: TVariables) => Promise<boolean>;
}

/**
 * `useModuleQuery` voor een query die de aanroeper zelf start (ADR 0028, besluit 1): `errorPolicy: "all"` en elke fout vertaald
 * naar een van de vier uitkomsten, zonder dat de aanroeper een `catch` nodig heeft.
 */
export const useModuleLazyQuery = <
  TData,
  TVariables extends OperationVariables = OperationVariables,
>(
  module: string | undefined,
  query: TypedDocumentNode<TData, TVariables>,
): ModuleLazyQueryResultaat<TData, TVariables> => {
  // De configuratie komt rechtstreeks uit FrontendConfigContext: de contexten die deze hook gebruiken staan boven AppProvider.
  const { features } = useFrontendConfig();
  const enabled = !module || moduleToestand(features, module).enabled;
  const [loadQuery, resultaat] = useLazyQuery(query, { errorPolicy: "all" });
  const [laadFout, setLaadFout] = useState<PortaalFout>();

  const laad = useCallback(
    async (variables: TVariables) => {
      if (!enabled) return false;
      try {
        const { error } = await loadQuery({ variables });
        setLaadFout(error ? vertaalFout(error) : undefined);
        return !error;
      } catch (error) {
        setLaadFout(vertaalFout(error));
        return false;
      }
    },
    [enabled, loadQuery],
  );

  return {
    data: resultaat.data as TData | undefined,
    loading: resultaat.loading,
    fout: enabled ? laadFout : { uitkomst: "module-niet-beschikbaar", module },
    laad,
  };
};

export default useModuleLazyQuery;
