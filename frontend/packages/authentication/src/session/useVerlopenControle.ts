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
import { useCallback, useEffect, useRef } from "react";
import type { SessieStatus } from "./sessie";

/**
 * Een 401 zegt dat de sessie waarschijnlijk is verlopen. Deze hook haalt dan opnieuw de sessiestatus op: de BFF geeft voor een
 * verlopen sessie een anonieme status met de inlogmiddelen, die de inlogpagina nodig heeft. Meerdere aanroepen tegelijk geven één
 * ophaling. Een nog ingelogde status laat de app staan (een losse 401); een anonieme status gaat naar `bijVerlopen`, een mislukte
 * ophaling naar `bijFout`.
 */
export const useVerlopenControle = (
  haalStatus: () => Promise<SessieStatus>,
  bijVerlopen: (status: SessieStatus) => void,
  bijFout: () => void,
) => {
  const actueel = useRef({ haalStatus, bijVerlopen, bijFout });
  useEffect(() => {
    actueel.current = { haalStatus, bijVerlopen, bijFout };
  });
  const lopend = useRef(false);

  return useCallback(() => {
    if (lopend.current) return;
    lopend.current = true;
    actueel.current
      .haalStatus()
      .then((status) => {
        if (!status.ingelogd) {
          actueel.current.bijVerlopen(status);
          return;
        }
        // Een terugkerende 401/403 bij een geldige sessie mag niet volledig stil blijven.
        // eslint-disable-next-line no-console -- diagnose voor een 401/403 terwijl de sessie nog geldig is
        console.warn(
          "401/403 ontvangen terwijl de sessie nog geldig is; de sessie blijft staan.",
        );
      })
      .catch(() => actueel.current.bijFout())
      .finally(() => {
        lopend.current = false;
      });
  }, []);
};
