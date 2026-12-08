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
import { BASIC_ACTIVITY_EVENTS } from "../components/IdleTimer";
import { ACTIVITEIT_PAD } from "./sessie";
import useSessieFetch from "./useSessieFetch";

/** Hoogstens één melding per minuut, hoe actief de burger ook is. */
export const MELDING_INTERVAL_MS = 60 * 1000;

/**
 * Houdt de activiteit van de backend gelijk aan die van de burger (de backend is leidend voor de inactiviteitssessie): bij
 * dezelfde gebeurtenissen als `IdleTimer` een `POST` naar het activiteitsendpoint. De eerste activiteit meldt direct; daarna
 * hoogstens eens per minuut. Activiteit binnen die minuut krijgt een nastuurping aan het einde ervan, zodat de backend nooit
 * meer dan een minuut achterloopt op de timer van de frontend. Geeft een functie terug die direct meldt, voor een expliciete
 * handeling zoals "Ingelogd blijven". Een fout bij het melden toont niets: een verlopen sessie meldt `useSessieFetch` zelf, en
 * een tijdelijke fout loopt bij de volgende melding weer goed. Dit staat los van `autoIdleSessionLogout`: die schakelt alleen
 * de waarschuwing en het uitloggen in de frontend.
 */
const useActiviteitMelding = (): (() => void) => {
  const sessieFetch = useSessieFetch();
  const laatsteMelding = useRef(0);
  const nastuur = useRef<ReturnType<typeof setTimeout> | null>(null);

  const meld = useCallback(() => {
    if (nastuur.current) {
      clearTimeout(nastuur.current);
      nastuur.current = null;
    }
    laatsteMelding.current = Date.now();
    sessieFetch(ACTIVITEIT_PAD, { method: "POST" }).catch(() => undefined);
  }, [sessieFetch]);

  useEffect(() => {
    const bijActiviteit = () => {
      const sindsMelding = Date.now() - laatsteMelding.current;
      if (sindsMelding >= MELDING_INTERVAL_MS) meld();
      else if (!nastuur.current)
        nastuur.current = setTimeout(meld, MELDING_INTERVAL_MS - sindsMelding);
    };
    BASIC_ACTIVITY_EVENTS.forEach((type) =>
      window.addEventListener(type, bijActiviteit),
    );
    return () => {
      BASIC_ACTIVITY_EVENTS.forEach((type) =>
        window.removeEventListener(type, bijActiviteit),
      );
      if (nastuur.current) clearTimeout(nastuur.current);
      nastuur.current = null;
    };
  }, [meld]);

  return meld;
};

export default useActiviteitMelding;
