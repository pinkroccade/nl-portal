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
import type { ReactNode } from "react";
import { act, renderHook, waitFor } from "@testing-library/react";
import { ApolloLink, type Operation } from "@apollo/client";
import { MockedProvider } from "@apollo/client/testing/react";
import { MockLink, type MockedResponse } from "@apollo/client/testing";
import {
  GetZakenDocument,
  ZaakLijstItemFragment,
} from "@nl-portal/nl-portal-api";
import AppContext from "../../contexts/AppContext";
import FrontendConfigContext from "../../contexts/FrontendConfigContext";
import useZakenLijst from "../../hooks/useZakenLijst";
import type { Features } from "../../utils/frontend-config";
import { getZaken } from "../mock/data/zaken.mock";

const featuresMet = (toggles: Partial<Features["toggles"]>): Features =>
  ({
    modules: { zaken: { enabled: true, status: "up" } },
    toggles: { casesPartialSearchEnabled: false, ...toggles },
  }) as unknown as Features;

/** Rendert de hook met een link die elk verzoek vastlegt voordat de mock-link het beantwoordt. */
const renderZakenLijst = (
  mocks: MockedResponse<Record<string, unknown>>[],
  toggles: Partial<Features["toggles"]> = {},
) => {
  const verzoeken: Operation<Record<string, unknown>>[] = [];
  const features = featuresMet(toggles);
  const link = ApolloLink.from([
    new ApolloLink((operation, forward) => {
      verzoeken.push(operation);
      return forward(operation);
    }),
    new MockLink(mocks),
  ]);

  const { result } = renderHook(() => useZakenLijst(), {
    wrapper: ({ children }: { children: ReactNode }) => (
      <MockedProvider link={link}>
        <FrontendConfigContext.Provider
          value={{
            features,
            markeerModuleUit: () => {},
            ververs: async () => {},
          }}
        >
          <AppContext.Provider value={{ features } as never}>
            {children}
          </AppContext.Provider>
        </FrontendConfigContext.Provider>
      </MockedProvider>
    ),
  });

  return { result, verzoeken };
};

describe("useZakenLijst", () => {
  it("geeft de lopende en de afgeronde zaken getypeerd als lijstfragment terug, zonder cast", async () => {
    const { result, verzoeken } = renderZakenLijst([
      getZaken({ pageSize: 10, isOpen: true }),
      getZaken({ pageSize: 10, isOpen: false }),
    ]);

    await waitFor(() => {
      expect(result.current.lopend.content).not.toBeUndefined();
    });

    const lopend: ZaakLijstItemFragment[] | undefined =
      result.current.lopend.content;
    const afgerond: ZaakLijstItemFragment[] | undefined =
      result.current.afgerond.content;

    expect(lopend?.some((zaak) => zaak.status?.statustype.isEindstatus)).toBe(
      false,
    );
    expect(
      afgerond?.every((zaak) => zaak.status?.statustype.isEindstatus),
    ).toBe(true);
    expect(verzoeken.map((verzoek) => verzoek.variables)).toEqual([
      { isOpen: true, pageSize: 10 },
      { isOpen: false, pageSize: 10 },
    ]);
  });

  it("geeft de ontbrekende bronnen van de lijst als onvolledig terug, ook bij een lege lijst", async () => {
    const { result } = renderZakenLijst([
      getZaken({
        pageSize: 10,
        isOpen: true,
        content: [],
        ontbrekendeBronnen: [
          {
            bronlabel: "vergunningsysteem",
            correlatieId: "corr-1",
            reden: "TE_TRAAG",
          },
        ],
      }),
      getZaken({ pageSize: 10, isOpen: false }),
    ]);

    await waitFor(() => {
      expect(result.current.lopend.content).toEqual([]);
    });
    expect(result.current.lopend.onvolledig?.ontbrekendeBronnen).toEqual([
      expect.objectContaining({
        bronlabel: "vergunningsysteem",
        correlatieId: "corr-1",
        reden: "TE_TRAAG",
      }),
    ]);
    expect(result.current.afgerond.onvolledig).toBeUndefined();
  });

  it("geeft een afgekapte lijst zonder ontbrekende bron als onvolledig terug", async () => {
    const { result } = renderZakenLijst([
      getZaken({ pageSize: 10, isOpen: true, afgekapt: true }),
      getZaken({ pageSize: 10, isOpen: false }),
    ]);

    await waitFor(() => {
      expect(result.current.lopend.content).not.toBeUndefined();
    });
    expect(result.current.lopend.onvolledig).toEqual({
      ontbrekendeBronnen: [],
      afgekapt: true,
    });
    expect(result.current.afgerond.onvolledig).toBeUndefined();
  });

  it("haalt bij een tabwissel naar afgeronde zaken die lijst opnieuw op met de zoekterm en de paginaindex", async () => {
    const { result, verzoeken } = renderZakenLijst([
      getZaken({ pageSize: 10, isOpen: true }),
      getZaken({ pageSize: 10, isOpen: false }),
    ]);
    await waitFor(() => {
      expect(result.current.lopend.content).not.toBeUndefined();
    });
    expect(verzoeken).toHaveLength(2);

    await act(async () => {
      result.current.onTabChange(1);
    });

    await waitFor(() => {
      expect(verzoeken).toHaveLength(3);
    });
    expect(verzoeken[2].variables).toMatchObject({
      isOpen: false,
      identificatie: "",
      page: 1,
    });
  });

  it("haalt bij een paginawissel op de lopende zaken die pagina opnieuw op en onthoudt de index", async () => {
    const { result, verzoeken } = renderZakenLijst([
      getZaken({ pageSize: 10, isOpen: true }),
      getZaken({ pageSize: 10, isOpen: false }),
      getZaken({ pageSize: 10, isOpen: true, page: 2 }),
    ]);
    await waitFor(() => {
      expect(verzoeken).toHaveLength(2);
    });

    act(() => {
      result.current.onPageChange(1);
    });

    await waitFor(() => {
      expect(result.current.lopend.index).toBe(1);
    });
    expect(verzoeken).toHaveLength(3);
    expect(verzoeken[2].variables).toMatchObject({ isOpen: true, page: 2 });
  });

  it.each([
    [false, "identificatie", "identificatieContains"],
    [true, "identificatieContains", "identificatie"],
  ] as const)(
    "zoekt via de parameter %s als casesPartialSearchEnabled %s is",
    async (casesPartialSearchEnabled, zoekparameter, andereParameter) => {
      const { result, verzoeken } = renderZakenLijst(
        [
          getZaken({ pageSize: 10, isOpen: true }),
          getZaken({ pageSize: 10, isOpen: false }),
          getZaken({ pageSize: 10, isOpen: true, identificatie: "ZAAK-1" }),
          {
            request: {
              query: GetZakenDocument,
              variables: {
                isOpen: true,
                pageSize: 10,
                identificatieContains: "ZAAK-1",
              },
            },
            result: getZaken({ pageSize: 10, isOpen: true }).result,
          },
        ],
        { casesPartialSearchEnabled },
      );
      await waitFor(() => {
        expect(verzoeken).toHaveLength(2);
      });

      act(() => {
        result.current.handleFormSubmit("ZAAK-1");
      });

      await waitFor(() => {
        expect(verzoeken).toHaveLength(3);
      });
      expect(verzoeken[2].variables).toMatchObject({
        isOpen: true,
        [zoekparameter]: "ZAAK-1",
      });
      expect(verzoeken[2].variables).not.toHaveProperty(andereParameter);
    },
  );
});
