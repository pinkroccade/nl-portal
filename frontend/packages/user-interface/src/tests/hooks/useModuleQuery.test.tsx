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
import { renderHook, waitFor } from "@testing-library/react";
import { gql, TypedDocumentNode } from "@apollo/client";
import { MockedProvider } from "@apollo/client/testing/react";
import FrontendConfigContext from "../../contexts/FrontendConfigContext";
import useModuleQuery from "../../hooks/useModuleQuery";
import { Features } from "../../utils/frontend-config";

interface Lijst {
  lijst: {
    items: { id: string }[];
    ontbrekendeBronnen: {
      bronlabel: string;
      correlatieId: string | null;
      reden: string | null;
    }[];
    afgekapt: boolean;
  };
}

const LIJST: TypedDocumentNode<Lijst> = gql`
  query Lijst {
    lijst {
      items {
        id
      }
      ontbrekendeBronnen {
        bronlabel
        correlatieId
        reden
      }
      afgekapt
    }
  }
`;

const wrapper = (mocks: object[]) => {
  const Wrapper = ({ children }: { children: ReactNode }) => (
    <FrontendConfigContext.Provider
      value={{
        features: {
          modules: { zaken: { enabled: true, status: "up" } },
        } as unknown as Features,
        markeerModuleUit: () => {},
        ververs: () => Promise.resolve(),
      }}
    >
      <MockedProvider mocks={mocks} defaultOptions={{}}>
        {children}
      </MockedProvider>
    </FrontendConfigContext.Provider>
  );
  return Wrapper;
};

const antwoord = (lijst: Partial<Lijst["lijst"]>) => ({
  request: { query: LIJST },
  result: {
    data: {
      lijst: {
        items: [{ id: "1" }],
        ontbrekendeBronnen: [],
        afgekapt: false,
        ...lijst,
      },
    },
  },
});

const selecteer = (data: Lijst) => ({
  ontbrekendeBronnen: data.lijst.ontbrekendeBronnen,
  afgekapt: data.lijst.afgekapt,
});

const renderLijst = (mocks: object[]) =>
  renderHook(() => useModuleQuery("zaken", LIJST, { onvolledig: selecteer }), {
    wrapper: wrapper(mocks),
  });

describe("useModuleQuery: onvolledig", () => {
  it("geeft de data en de ontbrekende bron terug als onvolledig, zonder fout", async () => {
    const { result } = renderLijst([
      antwoord({
        ontbrekendeBronnen: [
          {
            bronlabel: "Vergunningsysteem",
            correlatieId: "abc-1",
            reden: "NIET_BEREIKBAAR",
          },
        ],
      }),
    ]);

    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.data?.lijst.items).toHaveLength(1);
    expect(result.current.fout).toBeUndefined();
    expect(result.current.onvolledig).toEqual({
      ontbrekendeBronnen: [
        {
          bronlabel: "Vergunningsysteem",
          correlatieId: "abc-1",
          reden: "NIET_BEREIKBAAR",
        },
      ],
      afgekapt: false,
    });
  });

  it("geeft onvolledig ook bij een lege lijst met een ontbrekende bron", async () => {
    const { result } = renderLijst([
      antwoord({
        items: [],
        ontbrekendeBronnen: [
          { bronlabel: "Vergunningsysteem", correlatieId: null, reden: null },
        ],
      }),
    ]);

    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.data?.lijst.items).toEqual([]);
    expect(result.current.onvolledig?.ontbrekendeBronnen).toHaveLength(1);
  });

  it("geeft onvolledig voor een afgekapte lijst zonder ontbrekende bron", async () => {
    const { result } = renderLijst([antwoord({ afgekapt: true })]);

    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.onvolledig).toEqual({
      ontbrekendeBronnen: [],
      afgekapt: true,
    });
  });

  it("geeft geen onvolledig als alles volledig is", async () => {
    const { result } = renderLijst([antwoord({})]);

    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.onvolledig).toBeUndefined();
  });

  it("geeft geen onvolledig zonder optie: de hook weet niets van het veld", async () => {
    const { result } = renderHook(() => useModuleQuery("zaken", LIJST), {
      wrapper: wrapper([
        antwoord({
          ontbrekendeBronnen: [
            { bronlabel: "Vergunningsysteem", correlatieId: null, reden: null },
          ],
        }),
      ]),
    });

    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.onvolledig).toBeUndefined();
  });

  it("laat alle bronnen weg de bestaande fout zijn: geen data, geen onvolledig", async () => {
    const { result } = renderLijst([
      {
        request: { query: LIJST },
        result: {
          data: null,
          errors: [
            {
              message: "alle bronnen weg",
              extensions: { code: "KOPPELING_FOUT", correlatieId: "abc-2" },
            },
          ],
        },
      },
    ]);

    await waitFor(() => expect(result.current.loading).toBe(false));

    expect(result.current.data ?? undefined).toBeUndefined();
    expect(result.current.onvolledig).toBeUndefined();
    expect(result.current.fout).toEqual({
      uitkomst: "koppelingsfout",
      code: "KOPPELING_FOUT",
      correlatieId: "abc-2",
    });
  });
});
