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
import { describe, expect, it } from "vitest";
import { ReactNode } from "react";
import { act, renderHook, waitFor } from "@testing-library/react";
import { MockedProvider } from "@apollo/client/testing/react";
import { GetPersoonV2Document } from "@nl-portal/nl-portal-api";
import FrontendConfigContext from "../../contexts/FrontendConfigContext";
import useModuleLazyQuery from "../../hooks/useModuleLazyQuery";
import { Features } from "../../utils/frontend-config";

const metModules = (
  modules: Record<string, { enabled: boolean; status: string }>,
  mocks: object[],
) => {
  const Wrapper = ({ children }: { children: ReactNode }) => (
    <FrontendConfigContext.Provider
      value={{
        features: { modules } as unknown as Features,
        markeerModuleUit: () => {},
        ververs: () => Promise.resolve(),
      }}
    >
      <MockedProvider mocks={mocks}>{children}</MockedProvider>
    </FrontendConfigContext.Provider>
  );
  return Wrapper;
};

const koppelingsfout = {
  request: { query: GetPersoonV2Document, variables: {} },
  result: {
    data: null,
    errors: [
      {
        message: "BRP niet bereikbaar",
        extensions: {
          code: "KOPPELING_FOUT",
          correlatieId: "5d0c-4a1e-9b77",
        },
      },
    ],
  },
};

describe("useModuleLazyQuery", () => {
  it("geeft een koppelingsfout terug met het referentienummer in plaats van te gooien", async () => {
    const { result } = renderHook(
      () => useModuleLazyQuery(undefined, GetPersoonV2Document),
      { wrapper: metModules({}, [koppelingsfout]) },
    );

    let gelukt = true;
    await act(async () => {
      gelukt = await result.current.laad({});
    });

    expect(gelukt).toBe(false);
    await waitFor(() =>
      expect(result.current.fout).toEqual({
        uitkomst: "koppelingsfout",
        code: "KOPPELING_FOUT",
        correlatieId: "5d0c-4a1e-9b77",
      }),
    );
  });

  it("stuurt geen verzoek als de module uit staat en meldt module niet beschikbaar", async () => {
    let verzoeken = 0;
    const gevolgd = {
      ...koppelingsfout,
      result: () => {
        verzoeken++;
        return { data: { getPersoonV2: null } };
      },
    };
    const { result } = renderHook(
      () => useModuleLazyQuery("openklant", GetPersoonV2Document),
      {
        wrapper: metModules(
          { openklant: { enabled: false, status: "unknown" } },
          [gevolgd],
        ),
      },
    );

    let gelukt = true;
    await act(async () => {
      gelukt = await result.current.laad({});
    });

    expect(gelukt).toBe(false);
    expect(verzoeken).toBe(0);
    expect(result.current.fout).toEqual({
      uitkomst: "module-niet-beschikbaar",
      module: "openklant",
    });
  });
});
