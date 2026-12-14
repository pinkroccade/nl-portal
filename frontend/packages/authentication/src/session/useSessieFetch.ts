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
import { useCallback, useContext } from "react";
import SessionContext from "./sessieContext";
import {
  csrfHeaders,
  isZelfdeOrigin,
  isGeenToegangAntwoord,
  SESSIE_VERLOPEN_STATUSSEN,
} from "./sessie";

/** Bewust geen `Request`: de headers daarvan zouden stil verdwijnen. */
type SessieFetch = (
  input: string | URL,
  init?: RequestInit,
) => Promise<Response>;

/**
 * Een `fetch` voor eigen aanroepen naar de BFF (binaire download, multipart-upload) die ApiProvider niet kan doen: stuurt
 * `credentials: "same-origin"` en de CSRF-header mee en meldt een 401 of 403 als verlopen sessie, zoals ApiProvider dat voor GraphQL doet. Een 403 `GEEN_TOEGANG` van de eigen backend is geen verlopen sessie (#1172).
 * De response gaat ongewijzigd terug naar de aanroeper. Buiten een SessionProvider is er niets om te melden: dan is het gewone fetch.
 */
const useSessieFetch = (): SessieFetch => {
  const { markeerVerlopen } = useContext(SessionContext);

  return useCallback<SessieFetch>(
    async (input, init) => {
      const headers = new Headers(init?.headers);
      Object.entries(csrfHeaders({ url: input, method: init?.method })).forEach(
        ([naam, waarde]) => headers.set(naam, waarde),
      );

      // eslint-disable-next-line no-restricted-syntax -- dit is de ene plek die kale fetch omhult met credentials, CSRF en 401-afhandeling.
      const response = await fetch(input, {
        credentials: "same-origin",
        ...init,
        headers,
      });
      if (
        SESSIE_VERLOPEN_STATUSSEN.includes(response.status) &&
        isZelfdeOrigin(response.url || input) &&
        !(await isGeenToegangAntwoord(response))
      )
        markeerVerlopen?.();
      return response;
    },
    [markeerVerlopen],
  );
};

export default useSessieFetch;
