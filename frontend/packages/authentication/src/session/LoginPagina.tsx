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
import { useId } from "react";
import {
  Alert,
  Button,
  Heading1,
  Heading2,
  Link,
  Paragraph,
} from "@utrecht/component-library-react";
import { FormattedMessage, useIntl } from "react-intl";
import stijl from "./LoginPagina.module.css";
import DigidLogo from "./DigidLogo";
import { loginUrl, type SessieStatus } from "./sessie";

export type Melding = "mislukt" | "geannuleerd" | "verlopen" | "fout";

type Props = {
  sessie?: SessieStatus;
  melding?: Melding;
  /** Waar na het inloggen naartoe wordt teruggekeerd. */
  terugkeer?: string;
  navigeer: (url: string) => void;
};

const DIGID = "digid";
const DIGID_MACHTIGEN = "digid-machtigen";

/** Eén kaart per inlogmiddel; DigiD en DigiD als gemachtigde delen één kaart (Logius). Inactieve middelen komen er niet in. */
const kaartMiddelen = (middelen: string[]): string[] => [
  ...new Set(middelen.map((m) => (m === DIGID_MACHTIGEN ? DIGID : m))),
];

/**
 * De publieke inlogpagina (`/inloggen`). Elke knop navigeert in hetzelfde venster naar de backend: geen pop-ups of nieuwe tabbladen.
 */
export const LoginPagina = ({
  sessie,
  melding,
  terugkeer,
  navigeer,
}: Props) => {
  const idVoorvoegsel = useId();
  const intl = useIntl();
  const organisatie = intl.formatMessage({
    id: "auth.login.organisatie",
    defaultMessage: "",
  });
  const loginPad = sessie?.loginPad;
  const middelen = sessie?.inlogmiddelen ?? [];
  const start = (middel: string) =>
    loginPad && navigeer(loginUrl(loginPad, middel, terugkeer));

  return (
    <main className={stijl.pagina}>
      <header className={stijl.kop}>
        {organisatie && (
          <Paragraph className={stijl.organisatie}>{organisatie}</Paragraph>
        )}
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
        {loginPad &&
          kaartMiddelen(middelen).map((middel) => {
            const kopId = `${idVoorvoegsel}-${middel}`;
            const isDigid = middel === DIGID;
            const omschrijving = isDigid
              ? ""
              : intl.formatMessage({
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
                  {isDigid && <DigidLogo className={stijl.logo} />}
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
                  {isDigid ? (
                    <>
                      {middelen.includes(DIGID) && (
                        <Button
                          type="button"
                          appearance="primary-action-button"
                          className={stijl.knop}
                          onClick={() => start(DIGID)}
                        >
                          <FormattedMessage id="auth.login.digid.inloggen" />
                        </Button>
                      )}
                      {middelen.includes(DIGID_MACHTIGEN) && (
                        <Button
                          type="button"
                          appearance="secondary-action-button"
                          className={stijl.knop}
                          onClick={() => start(DIGID_MACHTIGEN)}
                        >
                          <FormattedMessage id="auth.login.digid.gemachtigde" />
                        </Button>
                      )}
                      <Link
                        href="https://digid.nl"
                        className={stijl["kaart-link"]}
                      >
                        <FormattedMessage id="auth.login.digid.meer" />
                      </Link>
                    </>
                  ) : (
                    <Button
                      type="button"
                      appearance="primary-action-button"
                      className={stijl.knop}
                      onClick={() => start(middel)}
                    >
                      <FormattedMessage
                        id={`auth.login.button.${middel}`}
                        defaultMessage={middel}
                      />
                    </Button>
                  )}
                </div>
              </section>
            );
          })}
      </div>
    </main>
  );
};

export default LoginPagina;
