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
import { createContext, useContext, useEffect, useMemo, useState } from "react";
import {
  ApolloClient,
  ApolloLink,
  HttpLink,
  InMemoryCache,
  InMemoryCacheConfig,
} from "@apollo/client";
import { ApolloProvider } from "@apollo/client/react";
import {
  csrfHeaders,
  formatUrlTrailingSlash,
  SessionContext,
} from "@nl-portal/nl-portal-authentication";
import React from "react";
import { defaultInMemoryCacheOptions } from "../constants/apollo-cache";
import {
  maakModuleFoutLink,
  ModuleFoutCallbackHouder,
  ModuleFoutCallbacks,
} from "./module-fout-link";

interface ContextProps {
  restUri: string;
}

/** GraphQL meldt een verlopen sessie met HTTP 200 en `errors[].extensions.code === "UNAUTHENTICATED"`. */
const isOngeauthenticeerd = async (response: Response): Promise<boolean> => {
  try {
    const body = (await response.clone().json()) as {
      errors?: { extensions?: { code?: string } }[];
    };
    return (
      body.errors?.some(
        (fout) => fout.extensions?.code === "UNAUTHENTICATED",
      ) ?? false
    );
  } catch {
    return false;
  }
};

const ApiContext = createContext({} as ContextProps);

interface Props extends ModuleFoutCallbacks {
  children: React.ReactNode;
  graphqlUri: string;
  restUri: string;
  inMemoryCacheOptions?: InMemoryCacheConfig;
}

export const ApiProvider = ({
  children,
  graphqlUri,
  restUri,
  inMemoryCacheOptions = defaultInMemoryCacheOptions,
  onModuleNietBeschikbaar,
  onNetwerkfout,
}: Props) => {
  // De callbacks staan in een ref: de client wordt één keer gemaakt en moet toch de nieuwste callbacks aanroepen.
  const [callbacks] = useState(() => new ModuleFoutCallbackHouder());
  useEffect(() => {
    callbacks.zet({ onModuleNietBeschikbaar, onNetwerkfout });
  }, [callbacks, onModuleNietBeschikbaar, onNetwerkfout]);
  const formattedGraphqlUri = formatUrlTrailingSlash(graphqlUri, false);
  const formattedRestUri = formatUrlTrailingSlash(restUri, false);
  const { markeerVerlopen } = useContext(SessionContext);

  // Same-origin met het sessiecookie; elke aanroep stuurt het CSRF-token mee. Een 401 betekent dat de sessie is verlopen:
  // de sessie-provider toont dan een melding en een weg terug naar inloggen.
  const link = useMemo(
    () =>
      new HttpLink({
        uri: formattedGraphqlUri,
        credentials: "same-origin",
        fetch: async (input, init) => {
          // eslint-disable-next-line no-restricted-syntax -- dit ís de plek waar de browserplatform-poort naar verwijst: hier wordt het CSRF-token aan elke aanroep toegevoegd.
          const response = await fetch(input, {
            ...init,
            headers: {
              ...(init?.headers as Record<string, string>),
              ...csrfHeaders({
                url:
                  typeof input === "string" || input instanceof URL
                    ? input
                    : input.url,
                method:
                  init?.method ??
                  (typeof input === "object" && "method" in input
                    ? input.method
                    : undefined),
              }),
            },
          });
          if (response.status === 401) markeerVerlopen?.();
          else if (await isOngeauthenticeerd(response)) markeerVerlopen?.();
          return response;
        },
      }),
    [formattedGraphqlUri, markeerVerlopen],
  );

  const [client] = useState(
    () =>
      new ApolloClient({
        cache: new InMemoryCache(inMemoryCacheOptions),
        link: ApolloLink.from([
          maakModuleFoutLink(() => callbacks.huidig()),
          link,
        ]),
      }),
  );

  // eslint-disable-next-line no-restricted-properties -- het REST-pad (geen sessiegegeven) voor FormIoUploader, die buiten de React-boom draait en ApiContext niet kan lezen. Zie #707.
  sessionStorage.setItem("REST_URI", formattedRestUri);

  return (
    <ApiContext.Provider value={{ restUri: formattedRestUri }}>
      <ApolloProvider client={client}>{children}</ApolloProvider>
    </ApiContext.Provider>
  );
};

export default ApiContext;
