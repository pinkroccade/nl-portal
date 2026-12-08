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
import React, { useContext, useEffect, useMemo, useState } from "react";
import ProtectedApp from "../components/ProtectedApp";
import SessionContext, { type SessionContextInterface } from "./sessieContext";
import { useVerlopenControle } from "./useVerlopenControle";
import LoginPagina, { type Melding } from "./LoginPagina";
import {
  haalSessie,
  INLOG_ROUTE,
  inlogMelding,
  inlogRouteUrl,
  logoutViaFormulier,
  terugkeerPad,
  type Locatie,
  type SessieStatus,
} from "./sessie";

export type { SessionContextInterface };

export const useSession = () => useContext(SessionContext);

export type SessionProviderProps = {
  children: React.ReactNode;
  autoIdleSessionLogout?: boolean;
  /** Valt terug op de inactiviteitstijd van de tenant uit de sessie, en anders op 15 minuten. */
  idleTimeoutMinutes?: number;
  /** Alleen voor tests. */
  haalStatus?: () => Promise<SessieStatus>;
  navigeer?: (url: string) => void;
  /** Kop en voet van de publieke inlogpagina; die staat buiten de ingelogde layout. */
  loginKop?: React.ReactNode;
  loginVoet?: React.ReactNode;
};

type Fase = "laden" | "ingelogd" | "anoniem" | "fout";

const huidigeLocatie = (): Locatie => ({
  pathname: window.location.pathname,
  search: window.location.search,
});

/**
 * Vervangt de OIDC-afhandeling in de browser: de gebruikersstatus komt uit het sessie-endpoint. Wie niet is ingelogd gaat naar de
 * publieke route `/inloggen` (met de deeplink als `returnTo`) en kiest daar een inlogmiddel; ook met één middel gebeurt dat niet
 * automatisch, zodat uitloggen op de inlogpagina eindigt. Een verlopen sessie of een fout toont de pagina op de plek zelf.
 */
export const SessionProvider = ({
  children,
  autoIdleSessionLogout,
  idleTimeoutMinutes,
  haalStatus = () => haalSessie(),
  navigeer = (url) => window.location.assign(url),
  loginKop,
  loginVoet,
}: SessionProviderProps) => {
  const [fase, setFase] = useState<Fase>("laden");
  const [sessie, setSessie] = useState<SessieStatus>();
  const [verlopen, setVerlopen] = useState(false);
  const [locatie, setLocatie] = useState<Locatie>(huidigeLocatie);

  /** Toont de inlogpagina voor een anonieme status; het terugkeerpad wijst naar de pagina waar de burger nu is. */
  const naarAnoniem = (status: SessieStatus) => {
    setLocatie(huidigeLocatie());
    setSessie(status);
    setFase("anoniem");
  };

  useEffect(() => {
    let actief = true;
    haalStatus()
      .then((status) => {
        if (!actief) return;
        if (status.ingelogd && window.location.pathname === INLOG_ROUTE) {
          // Een bestaande sessie toont geen inlogpagina: terug naar waar de bezoeker heen wilde.
          window.history.replaceState(
            null,
            "",
            terugkeerPad(huidigeLocatie()) ?? "/",
          );
        }
        if (!status.ingelogd && window.location.pathname !== INLOG_ROUTE) {
          // Anoniem: de inlogpagina krijgt een eigen, publieke route met de deeplink als terugkeerdoel.
          window.history.replaceState(
            null,
            "",
            inlogRouteUrl(huidigeLocatie()),
          );
        }
        if (status.ingelogd) {
          setSessie(status);
          setFase("ingelogd");
        } else naarAnoniem(status);
      })
      .catch(() => {
        if (actief) setFase("fout");
      });
    return () => {
      actief = false;
    };
    // Bewust één keer bij het laden: haalStatus heeft een standaardwaarde die elke render een nieuwe functie is, en de sessiestatus ophalen bij elke render zou het sessie-endpoint blijven aanroepen.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const markeerVerlopen = useVerlopenControle(
    haalStatus,
    (status) => {
      setVerlopen(true);
      naarAnoniem(status);
    },
    () => setFase("fout"),
  );

  const waarde = useMemo<SessionContextInterface | undefined>(
    () =>
      sessie?.ingelogd
        ? {
            sessie,
            isCompany: sessie.vertegenwoordigde === "bedrijf",
            isProxy: sessie.namensEenAnder === true,
            markeerVerlopen,
            logout: () => logoutViaFormulier(),
          }
        : undefined,
    [sessie, markeerVerlopen],
  );

  const melding: Melding | undefined =
    fase === "fout"
      ? "fout"
      : verlopen
        ? "verlopen"
        : inlogMelding(locatie.search);

  if (fase === "laden") return null;
  if (fase === "fout" || verlopen || fase === "anoniem")
    return (
      <LoginPagina
        melding={melding}
        sessie={sessie}
        terugkeer={terugkeerPad(locatie)}
        navigeer={navigeer}
        kop={loginKop}
        voet={loginVoet}
      />
    );
  if (!waarde) return null;

  const idleMinuten =
    idleTimeoutMinutes ??
    (sessie?.inactiviteitSeconden
      ? Math.floor(sessie.inactiviteitSeconden / 60)
      : undefined);

  return (
    <SessionContext.Provider value={waarde}>
      <ProtectedApp
        autoIdleSessionLogout={autoIdleSessionLogout}
        idleTimeoutMinutes={idleMinuten}
      >
        {children}
      </ProtectedApp>
    </SessionContext.Provider>
  );
};

export default SessionContext;
