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
import { useQuery } from "@apollo/client/react";
import { PortaalFout, vertaalFout } from "@nl-portal/nl-portal-api";
import { useFrontendConfig } from "../contexts/FrontendConfigContext";
import { moduleToestand } from "../utils/frontend-config";
import {
  naarOnvolledig,
  type Onvolledig,
  type OnvolledigeGegevens,
} from "../utils/onvolledig";

export type ModuleQueryOpties<
  TVariables extends OperationVariables,
  TData = unknown,
> = Omit<useQuery.Options<unknown, TVariables>, "errorPolicy"> & {
  /**
   * Haalt uit de data wat ontbreekt (ontbrekende bronnen, een afgekapte lijst), zodat de hook `onvolledig` kan teruggeven. De
   * hook kent de velden van de module niet; die staan alleen in deze selector. Zonder deze optie is `onvolledig` altijd leeg.
   */
  onvolledig?: (data: TData) => OnvolledigeGegevens | null | undefined;
};

export interface ModuleQueryResultaat<
  TData,
  TVariables extends OperationVariables,
> {
  data: TData | undefined;
  loading: boolean;
  /** De fout als een van de uitkomsten (ADR 0028); er kan tegelijk deeldata zijn. */
  fout?: PortaalFout;
  /**
   * De uitkomst "onvolledig" (ADR 0028, aanvulling #1116): er is data, maar een deel ontbreekt. Alleen gezet als `data` er is en
   * `opties.onvolledig` iets meldt; een lijst mag dan nooit als "leeg" of als compleet getoond worden. Alle bronnen weg is geen
   * onvolledig maar de fout in `fout`.
   */
  onvolledig?: Onvolledig;
  /** De module staat aan maar is verstoord; `<ModuleGate>` toont daarvoor de melding "tijdelijk niet beschikbaar". */
  degraded: boolean;
  /** Haalt opnieuw op. Een fout wordt niet ingeslikt maar komt in `fout`; de uitkomst is `true` bij succes. */
  refetch: (variables?: Partial<TVariables>) => Promise<boolean>;
}

/**
 * De ene ingang voor data van een backendmodule (ADR 0028, besluit 1): een Apollo-query met `errorPolicy: "all"`, zodat deeldata
 * met een fout zichtbaar blijft, en elke fout vertaald naar een van de uitkomsten. Staat de module uit, dan gaat er geen
 * verzoek de deur uit en is de uitkomst "module niet beschikbaar". Toon de uitkomst met `<ModuleList>` of `<FoutMelding>`.
 */
export const useModuleQuery = <
  TData,
  TVariables extends OperationVariables = OperationVariables,
>(
  /** De modulenaam; zonder naam is er geen module om op te wachten en gaat de query altijd uit. */
  module: string | undefined,
  query: TypedDocumentNode<TData, TVariables>,
  opties: ModuleQueryOpties<TVariables, TData> = {} as ModuleQueryOpties<
    TVariables,
    TData
  >,
): ModuleQueryResultaat<TData, TVariables> => {
  // De configuratie komt rechtstreeks uit FrontendConfigContext: AppProvider en UserProvider gebruiken deze hook en staan boven of
  // zijn zelf de bron van AppContext.
  const { features } = useFrontendConfig();
  const { enabled, degraded } = module
    ? moduleToestand(features, module)
    : { enabled: true, degraded: false };
  const [refetchFout, setRefetchFout] = useState<PortaalFout>();
  const { onvolledig: selecteerOnvolledig, ...queryOpties } = opties;
  const resultaat = useQuery(query, {
    ...queryOpties,
    skip: !enabled || opties.skip,
    errorPolicy: "all",
  } as useQuery.Options<TData, TVariables>);
  const { refetch: apolloRefetch } = resultaat;

  const refetch = useCallback(
    async (variables?: Partial<TVariables>) => {
      try {
        const { error } = await apolloRefetch(variables);
        setRefetchFout(error ? vertaalFout(error) : undefined);
        return !error;
      } catch (error) {
        setRefetchFout(vertaalFout(error));
        return false;
      }
    },
    [apolloRefetch],
  );

  let fout: PortaalFout | undefined;
  if (!enabled) fout = { uitkomst: "module-niet-beschikbaar", module };
  else if (refetchFout) fout = refetchFout;
  else if (resultaat.error) fout = vertaalFout(resultaat.error);

  const data = resultaat.data as TData | undefined;
  const onvolledig =
    enabled && data ? naarOnvolledig(selecteerOnvolledig?.(data)) : undefined;

  return {
    data,
    onvolledig,
    loading: enabled && resultaat.loading,
    fout,
    degraded,
    refetch,
  };
};

export default useModuleQuery;
