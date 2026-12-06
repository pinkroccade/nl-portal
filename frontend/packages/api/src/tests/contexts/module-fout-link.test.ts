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
import {
  ApolloClient,
  ApolloLink,
  gql,
  InMemoryCache,
  ServerError,
} from "@apollo/client";
import { MockLink } from "@apollo/client/testing";
import { GraphQLError } from "graphql";
import { describe, expect, it, vi } from "vitest";
import {
  maakModuleFoutLink,
  ModuleFoutCallbacks,
} from "../../contexts/module-fout-link";

const query = gql`
  query Test {
    test
  }
`;

const voerUit = async (
  mock: MockLink.MockedResponse,
  callbacks: ModuleFoutCallbacks,
) => {
  const client = new ApolloClient({
    cache: new InMemoryCache(),
    link: ApolloLink.from([
      maakModuleFoutLink(() => callbacks),
      new MockLink([mock]),
    ]),
  });

  await client.query({ query, fetchPolicy: "no-cache" }).catch(() => {});
};

describe("maakModuleFoutLink", () => {
  it("meldt MODULE_NOT_AVAILABLE met de modulenaam", async () => {
    const onModuleNietBeschikbaar = vi.fn();
    const onNetwerkfout = vi.fn();

    await voerUit(
      {
        request: { query },
        result: {
          errors: [
            new GraphQLError("Module 'openklant' is niet beschikbaar", {
              extensions: { code: "MODULE_NOT_AVAILABLE", module: "openklant" },
            }),
          ],
        },
      },
      { onModuleNietBeschikbaar, onNetwerkfout },
    );

    expect(onModuleNietBeschikbaar).toHaveBeenCalledExactlyOnceWith(
      "openklant",
    );
    expect(onNetwerkfout).not.toHaveBeenCalled();
  });

  it("negeert andere GraphQL-fouten", async () => {
    const onModuleNietBeschikbaar = vi.fn();
    const onNetwerkfout = vi.fn();

    await voerUit(
      {
        request: { query },
        result: {
          errors: [
            new GraphQLError("kapot", { extensions: { code: "INTERNAL" } }),
          ],
        },
      },
      { onModuleNietBeschikbaar, onNetwerkfout },
    );

    expect(onModuleNietBeschikbaar).not.toHaveBeenCalled();
    expect(onNetwerkfout).not.toHaveBeenCalled();
  });

  it("meldt een netwerkfout", async () => {
    const onNetwerkfout = vi.fn();

    await voerUit(
      { request: { query }, error: new Error("Failed to fetch") },
      { onNetwerkfout },
    );

    expect(onNetwerkfout).toHaveBeenCalledOnce();
  });

  it("meldt een koppelingsfout, zodat de modulestatus direct ververst", async () => {
    const onKoppelingsfout = vi.fn();
    const onNetwerkfout = vi.fn();

    await voerUit(
      {
        request: { query },
        result: {
          errors: [
            new GraphQLError("kapot", {
              extensions: { code: "KOPPELING_FOUT", correlatieId: "c-1" },
            }),
          ],
        },
      },
      { onKoppelingsfout, onNetwerkfout },
    );

    expect(onKoppelingsfout).toHaveBeenCalledOnce();
    expect(onNetwerkfout).not.toHaveBeenCalled();
  });

  it("meldt een verlopen sessie bij UNAUTHENTICATED", async () => {
    const onSessieVerlopen = vi.fn();

    await voerUit(
      {
        request: { query },
        result: {
          errors: [
            new GraphQLError("weg", {
              extensions: { code: "UNAUTHENTICATED" },
            }),
          ],
        },
      },
      { onSessieVerlopen },
    );

    expect(onSessieVerlopen).toHaveBeenCalledOnce();
  });

  it.each([401, 403])(
    "meldt een verlopen sessie bij HTTP %i en niet als netwerkfout",
    async (status) => {
      const onSessieVerlopen = vi.fn();
      const onNetwerkfout = vi.fn();

      await voerUit(
        {
          request: { query },
          error: new ServerError("weg", {
            response: new Response(null, { status }),
            bodyText: "",
          }),
        },
        { onSessieVerlopen, onNetwerkfout },
      );

      expect(onSessieVerlopen).toHaveBeenCalledOnce();
      expect(onNetwerkfout).not.toHaveBeenCalled();
    },
  );
});
