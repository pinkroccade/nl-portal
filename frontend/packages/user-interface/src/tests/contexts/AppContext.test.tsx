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
import { afterEach, describe, expect, it, vi } from "vitest";
import { useContext } from "react";
import { render, screen, waitFor } from "@testing-library/react";
import { MockLink } from "@apollo/client/testing";
import type { ApolloLink } from "@apollo/client";
import {
  GetOpenProductHoofdThemasByProductenDocument,
  GetUnopenedBerichtenCountDocument,
} from "@nl-portal/nl-portal-api";
import AppContext from "../../contexts/AppContext";
import TestProvider, { testPaths as paths } from "../../providers/TestProvider";

const Probe = () => {
  const { themes, themesFout } = useContext(AppContext);
  return (
    <>
      <p>{`menu met ${themes.length} themas`}</p>
      {themesFout && (
        <p>
          {themesFout.uitkomst} {themesFout.correlatieId}
        </p>
      )}
    </>
  );
};

describe("AppProvider", () => {
  // De fetch uit setupTests die /public/frontend beantwoordt; elke test zet hem terug.
  const echteFetch = globalThis.fetch;

  afterEach(() => {
    vi.stubGlobal("fetch", echteFetch);
  });

  const zetThemasAan = () =>
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const respons = await echteFetch(input, init);
        if (!String(input).includes("/public/frontend")) return respons;
        const features = (await respons.json()) as {
          toggles: Record<string, boolean>;
        };
        features.toggles.openProductEnabled = true;
        return {
          ok: true,
          status: 200,
          headers: new Headers(),
          json: () => Promise.resolve(features),
        } as Response;
      }),
    );

  it("toont de app zonder thema's en geeft de koppelingsfout van de themaquery door", async () => {
    zetThemasAan();

    render(
      <TestProvider
        mocks={[
          {
            request: {
              query: GetOpenProductHoofdThemasByProductenDocument,
              variables: {},
            },
            result: {
              data: null,
              errors: [
                {
                  message: "OpenProduct niet bereikbaar",
                  extensions: {
                    code: "KOPPELING_FOUT",
                    correlatieId: "0a1b-2c3d-4e5f",
                  },
                },
              ],
            },
          },
        ]}
        routes={[{ path: paths.overview, element: <Probe /> }]}
        initialIndex={0}
        initialEntries={[paths.overview]}
      />,
    );

    expect(await screen.findByText("menu met 0 themas")).toBeVisible();
    expect(
      await screen.findByText("koppelingsfout 0a1b-2c3d-4e5f"),
    ).toBeVisible();
  });

  it("stuurt de poll naar ongelezen berichten als achtergrondrequest, zodat hij de sessie niet openhoudt", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const respons = await echteFetch(input, init);
        if (!String(input).includes("/public/frontend")) return respons;
        const features = (await respons.json()) as {
          toggles: Record<string, boolean>;
        };
        features.toggles.messageCountEnabled = true;
        return {
          ok: true,
          status: 200,
          headers: new Headers(),
          json: () => Promise.resolve(features),
        } as Response;
      }),
    );
    const contexten: Record<string, unknown>[] = [];
    const berichtenNaam = (
      GetUnopenedBerichtenCountDocument.definitions[0] as {
        name?: { value: string };
      }
    ).name?.value;
    class VastleggendeLink extends MockLink {
      request(
        operation: ApolloLink.Operation,
        forward: ApolloLink.ForwardFunction,
      ) {
        if (operation.operationName === berichtenNaam)
          contexten.push(operation.getContext());
        return super.request(operation, forward);
      }
    }
    const link = new VastleggendeLink([
      {
        request: {
          query: GetUnopenedBerichtenCountDocument,
          variables: {},
        },
        result: { data: { getUnopenedBerichtenCount: 1 } },
      },
    ]);

    render(
      <TestProvider
        mocks={[]}
        link={link}
        routes={[{ path: paths.overview, element: <Probe /> }]}
        initialIndex={0}
        initialEntries={[paths.overview]}
      />,
    );

    await waitFor(() => expect(contexten.length).toBeGreaterThan(0));
    expect(contexten[0].headers).toEqual({ "X-NLP-Achtergrond": "1" });
  });
});
