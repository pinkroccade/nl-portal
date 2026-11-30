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
import React, {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useId,
  useMemo,
  useState,
} from "react";
import {
  Alert,
  Button,
  Heading1,
  Heading2,
  Paragraph,
} from "@utrecht/component-library-react";
import { FormattedMessage, useIntl } from "react-intl";
import stijl from "./LoginPagina.module.css";
import ProtectedApp from "../components/ProtectedApp";
import {
  haalSessie,
  loginUrl,
  logoutViaFormulier,
  type SessieStatus,
} from "./sessie";

export type SessionContextInterface = {
  sessie: SessieStatus;
  isCompany: boolean;
  isProxy: boolean;
  /** De backend gaf 401: de sessie is verlopen. De provider toont dan de melding en een weg terug naar inloggen. */
  markeerVerlopen: () => void;
  logout: () => void;
};

const SessionContext = createContext<SessionContextInterface>(
  {} as SessionContextInterface,
);

export const useSession = () => useContext(SessionContext);

export type SessionProviderProps = {
  children: React.ReactNode;
  autoIdleSessionLogout?: boolean;
  /** Valt terug op de inactiviteitstijd van de tenant uit de sessie, en anders op 15 minuten. */
  idleTimeoutMinutes?: number;
  /** Alleen voor tests. */
  haalStatus?: () => Promise<SessieStatus>;
  navigeer?: (url: string) => void;
};

type Fase = "laden" | "ingelogd" | "anoniem" | "fout";
type Melding = "mislukt" | "verlopen" | "fout";

const huidigPad = () => window.location.pathname + window.location.search;

const LoginPagina = ({
  sessie,
  melding,
  navigeer,
}: {
  sessie?: SessieStatus;
  melding?: Melding;
  navigeer: (url: string) => void;
}) => {
  const idVoorvoegsel = useId();
  const intl = useIntl();
  return (
    <main className={stijl.pagina}>
      <header className={stijl.kop}>
        <Heading1>
          <FormattedMessage id="auth.login.title" />
        </Heading1>
        <Paragraph className={stijl.intro}>
          <FormattedMessage id="auth.login.intro" defaultMessage=" " />
        </Paragraph>
      </header>
      {melding && (
        <div className={stijl.melding}>
          <Alert type="error" role="alert">
            <FormattedMessage id={`auth.login.${melding}`} />
          </Alert>
        </div>
      )}
      <div className={stijl.kaarten}>
        {sessie?.loginPad &&
          sessie.inlogmiddelen?.map((middel) => {
            const kopId = `${idVoorvoegsel}-${middel}`;
            const omschrijving = intl.formatMessage({
              id: `auth.login.omschrijving.${middel}`,
              defaultMessage: "",
            });
            return (
              <section
                key={middel}
                aria-labelledby={kopId}
                className={stijl.kaart}
              >
                <div className={stijl["kaart-kop"]}>
                  <Heading2 id={kopId} className={stijl["kaart-titel"]}>
                    <FormattedMessage
                      id={`auth.login.kaart.${middel}`}
                      defaultMessage={middel}
                    />
                  </Heading2>
                </div>
                <div className={stijl["kaart-inhoud"]}>
                  {omschrijving && <Paragraph>{omschrijving}</Paragraph>}
                </div>
                <div className={stijl["kaart-voet"]}>
                  <Button
                    type="button"
                    appearance="primary-action-button"
                    className={stijl.knop}
                    onClick={() =>
                      navigeer(loginUrl(sessie.loginPad!, middel, huidigPad()))
                    }
                  >
                    <FormattedMessage
                      id={`auth.login.button.${middel}`}
                      defaultMessage={middel}
                    />
                  </Button>
                </div>
              </section>
            );
          })}
      </div>
    </main>
  );
};

/**
 * Vervangt de OIDC-afhandeling in de browser: de gebruikersstatus komt uit het sessie-endpoint. Niet ingelogd en een enkel
 * ingeschakeld inlogmiddel: meteen naar de backend. Meerdere middelen, een mislukte login of een verlopen sessie: een melding en
 * een knop per middel (de volwaardige inlogpagina volgt in #485).
 */
export const SessionProvider = ({
  children,
  autoIdleSessionLogout,
  idleTimeoutMinutes,
  haalStatus = () => haalSessie(),
  navigeer = (url) => window.location.assign(url),
}: SessionProviderProps) => {
  const [fase, setFase] = useState<Fase>("laden");
  const [sessie, setSessie] = useState<SessieStatus>();
  const [verlopen, setVerlopen] = useState(false);

  useEffect(() => {
    let actief = true;
    haalStatus()
      .then((status) => {
        if (!actief) return;
        setSessie(status);
        setFase(status.ingelogd ? "ingelogd" : "anoniem");
      })
      .catch(() => {
        if (actief) setFase("fout");
      });
    return () => {
      actief = false;
    };
  }, []);

  const markeerVerlopen = useCallback(() => setVerlopen(true), []);
  const mislukt =
    new URLSearchParams(window.location.search).get("inloggen") === "mislukt";
  const enkelMiddel =
    sessie?.loginPad && sessie.inlogmiddelen?.length === 1
      ? sessie.inlogmiddelen[0]
      : undefined;

  useEffect(() => {
    if (fase === "anoniem" && !verlopen && !mislukt && enkelMiddel) {
      navigeer(loginUrl(sessie!.loginPad!, enkelMiddel, huidigPad()));
    }
  }, [fase, verlopen, mislukt, enkelMiddel]);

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

  if (fase === "laden") return null;
  if (fase === "fout")
    return <LoginPagina melding="fout" sessie={sessie} navigeer={navigeer} />;
  if (verlopen)
    return (
      <LoginPagina melding="verlopen" sessie={sessie} navigeer={navigeer} />
    );
  if (fase === "anoniem") {
    if (!mislukt && enkelMiddel) return null;
    return (
      <LoginPagina
        melding={mislukt ? "mislukt" : undefined}
        sessie={sessie}
        navigeer={navigeer}
      />
    );
  }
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
