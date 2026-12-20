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
import { useId, type MouseEvent, type ReactNode } from "react";
import {
  Alert,
  Button,
  Heading1,
  Heading2,
  Link,
  Paragraph,
} from "@utrecht/component-library-react";
import { FormattedMessage, useIntl } from "react-intl";
import "@gemeente-denhaag/card-authentication";
import "@gemeente-denhaag/card-group";
import stijl from "./LoginPagina.module.css";
import DigidLogo from "./DigidLogo";
import PijlIcoon from "./PijlIcoon";
import { loginUrl, type SessieStatus } from "./sessie";

export type Melding = "mislukt" | "geannuleerd" | "verlopen" | "fout";

type Props = {
  sessie?: SessieStatus;
  melding?: Melding;
  /** Waar na het inloggen naartoe wordt teruggekeerd. */
  terugkeer?: string;
  navigeer: (url: string) => void;
  /** Kop en voet rond de pagina, aangeleverd door de applicatie. */
  kop?: ReactNode;
  voet?: ReactNode;
};

const DIGID = "digid";
const DIGID_MACHTIGEN = "digid-machtigen";
const GEBRUIKERSNAAM = "gebruikersnaam";
const DIGID_AANVRAGEN = "https://digid.nl";

/**
 * Eén kaart per inlogmiddel. DigiD als gemachtigde is geen kaart maar een link boven de kaarten (Den Haag-sjabloon, Logius);
 * gebruikersnaam en wachtwoord is een platte link onder de kaarten.
 */
const kaartMiddelen = (middelen: string[]): string[] =>
  middelen.filter((m) => m !== DIGID_MACHTIGEN && m !== GEBRUIKERSNAAM);

/**
 * De publieke inlogpagina (`/inloggen`), opgebouwd volgens het Den Haag-loginsjabloon: kop, link voor gemachtigden en een rij
 * kaarten met logo, kop, ondertitel, knop en voettekst. Elke knop en link navigeert in hetzelfde venster naar de backend: geen
 * pop-ups of nieuwe tabbladen.
 */
export const LoginPagina = ({
  sessie,
  melding,
  terugkeer,
  navigeer,
  kop,
  voet,
}: Props) => {
  const idVoorvoegsel = useId();
  const intl = useIntl();
  // Een lege defaultMessage valt in react-intl terug op de sleutel zelf, dus alleen opvragen als de naam is ingesteld.
  const organisatie = intl.messages["auth.login.organisatie"]
    ? intl.formatMessage({ id: "auth.login.organisatie" })
    : "";
  const intro = intl.messages["auth.login.intro"]
    ? intl.formatMessage({ id: "auth.login.intro" })
    : "";
  const loginPad = sessie?.loginPad;
  const middelen = sessie?.inlogmiddelen ?? [];
  const start = (middel: string) =>
    loginPad && navigeer(loginUrl(loginPad, middel, terugkeer));
  const gebruikersnaamActief =
    Boolean(loginPad) && middelen.includes(GEBRUIKERSNAAM);
  const gemachtigdeUrl =
    loginPad && middelen.includes(DIGID_MACHTIGEN)
      ? loginUrl(loginPad, DIGID_MACHTIGEN, terugkeer)
      : undefined;

  return (
    <div
      className={`${stijl.kader} utrecht-document utrecht-document--surface`}
    >
      {kop}
      <main className={stijl.pagina}>
        <header className={stijl.kop}>
          {organisatie && (
            <Paragraph className={stijl.organisatie}>{organisatie}</Paragraph>
          )}
          <Heading1 className={stijl.titel}>
            <FormattedMessage id="auth.login.title" />
          </Heading1>
          {intro && <Paragraph>{intro}</Paragraph>}
          {gemachtigdeUrl && (
            <Paragraph>
              <FormattedMessage id="auth.login.gemachtigd.vraag" />{" "}
              <Link
                href={gemachtigdeUrl}
                onClick={(e: MouseEvent<HTMLAnchorElement>) => {
                  e.preventDefault();
                  navigeer(gemachtigdeUrl);
                }}
              >
                <FormattedMessage id="auth.login.digid.gemachtigde" />
              </Link>
            </Paragraph>
          )}
        </header>
        {melding && (
          <div className={stijl.melding}>
            <Alert type="error" role="alert">
              <FormattedMessage id={`auth.login.${melding}`} />
            </Alert>
          </div>
        )}
        <div className="denhaag-card-group denhaag-card-group--responsive denhaag-card-group--distanced">
          {loginPad &&
            kaartMiddelen(middelen).map((middel) => {
              const kopId = `${idVoorvoegsel}-${middel}`;
              const isDigid = middel === DIGID;
              const ondertitel = intl.formatMessage({
                id: `auth.login.ondertitel.${middel}`,
                defaultMessage: "",
              });
              return (
                <section
                  key={middel}
                  aria-labelledby={kopId}
                  className="denhaag-card-authentication"
                >
                  <header className="denhaag-card-authentication__header">
                    <hgroup className="denhaag-card-authentication__heading">
                      <Heading2
                        id={kopId}
                        className="denhaag-card-authentication__title"
                      >
                        <FormattedMessage
                          id={`auth.login.kaart.${middel}`}
                          defaultMessage={middel}
                        />
                      </Heading2>
                      {ondertitel && (
                        <Paragraph className="denhaag-card-authentication__subtitle">
                          {ondertitel}
                        </Paragraph>
                      )}
                    </hgroup>
                    {isDigid && (
                      <p className="denhaag-image denhaag-card-authentication__logo">
                        <DigidLogo className="denhaag-image__image" />
                      </p>
                    )}
                  </header>
                  <div className="denhaag-card-authentication__cta">
                    <div className="denhaag-button-group">
                      <Button
                        type="button"
                        appearance="primary-action-button"
                        className={`${stijl.knop} denhaag-card-authentication__cta-link`}
                        aria-describedby={kopId}
                        onClick={() => start(middel)}
                      >
                        <FormattedMessage id="auth.login.knop" />
                        <PijlIcoon className={stijl.pijl} />
                      </Button>
                    </div>
                  </div>
                  {isDigid && (
                    <footer className="denhaag-card-authentication__footer">
                      <Paragraph>
                        <FormattedMessage id="auth.login.digid.geen" />{" "}
                        <Link
                          href={DIGID_AANVRAGEN}
                          className={stijl["kaart-link"]}
                        >
                          <FormattedMessage id="auth.login.digid.aanvragen" />
                        </Link>
                      </Paragraph>
                    </footer>
                  )}
                </section>
              );
            })}
        </div>
        {loginPad && gebruikersnaamActief && (
          <Paragraph>
            <Link
              href={loginUrl(loginPad, GEBRUIKERSNAAM, terugkeer)}
              className={stijl["platte-link"]}
              onClick={(e: MouseEvent<HTMLAnchorElement>) => {
                e.preventDefault();
                start(GEBRUIKERSNAAM);
              }}
            >
              <FormattedMessage id="auth.login.gebruikersnaam" />
            </Link>
          </Paragraph>
        )}
      </main>
      {voet}
    </div>
  );
};

export default LoginPagina;
