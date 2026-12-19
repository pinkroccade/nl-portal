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
import { useLayoutEffect, useRef, useState } from "react";
import { FormattedMessage, useIntl } from "react-intl";
import { Paragraph } from "@utrecht/component-library-react";
import { Button } from "@gemeente-denhaag/button";
import { Footer } from "@gemeente-denhaag/footer";
import { ResponsiveContent } from "@gemeente-denhaag/responsive-content";
import { Link } from "@gemeente-denhaag/link";
import Heading from "../components/Heading";
import PageGrid from "../components/PageGrid";
import { useFrontendConfig } from "../contexts/FrontendConfigContext";
import {
  beoordeelContrast,
  type ContrastSoort,
  type ContrastUitkomst,
} from "../utils/contrast";
import { meetKleurpaar, naarHex } from "../utils/contrast-meting";
import styles from "./ToegankelijkheidPage.module.scss";

/** Zichtbaar nergens: de probes staan verborgen en meten alleen de stijl. */
const VOORBEELD = "Voorbeeld";

interface Paar {
  id: "tekst" | "link" | "knop" | "footer" | "focus";
  soort: ContrastSoort;
  /** Het element in de probe waarvan de berekende stijl wordt gemeten. */
  selector: string;
  eigenschap?: "color" | "outlineColor";
  probe: React.ReactNode;
}

/** De vaste lijst kleurparen van het actieve thema; elke probe gebruikt dezelfde componenten als de portal. */
const PAREN: Paar[] = [
  {
    id: "tekst",
    soort: "tekst",
    selector: "p",
    probe: <Paragraph>{VOORBEELD}</Paragraph>,
  },
  {
    id: "link",
    soort: "tekst",
    selector: "a",
    probe: (
      <Link href="#" tabIndex={-1}>
        {VOORBEELD}
      </Link>
    ),
  },
  {
    id: "knop",
    soort: "tekst",
    selector: "button",
    probe: <Button tabIndex={-1}>{VOORBEELD}</Button>,
  },
  {
    id: "footer",
    soort: "tekst",
    selector: "footer a",
    probe: <Footer legalData={[{ label: VOORBEELD, href: "#" }]} />,
  },
  {
    id: "focus",
    soort: "ui",
    selector: "a",
    eigenschap: "outlineColor",
    // Dezelfde Link als in de portal, met de focusklasse van het design system: die past exact de regel van `:focus-visible` toe
    // (`--denhaag-link-focus-outline-*`). Een pseudo-klasse is niet te meten, de klasse wel; zo volgt de meting het thema.
    probe: (
      <Link href="#" tabIndex={-1} className="denhaag-link denhaag-link--focus">
        {VOORBEELD}
      </Link>
    ),
  },
];

type Meting = {
  paar: Paar;
  uitkomst?: ContrastUitkomst;
  /** De gemeten, samengestelde kleuren (rgb), voor de weergave van het voorbeeld; afwezig als het paar niet te meten is. */
  kleuren?: { voorgrond: string; achtergrond: string };
};

/**
 * Het voorbeeld van één kleurpaar met precies de gemeten kleuren; decoratief (`aria-hidden`), want dezelfde informatie staat
 * als tekst in de cel. Een paar zonder meting krijgt een neutrale placeholder zonder kleuren.
 */
const Voorbeeld = ({ meting }: { meting: Meting }) => {
  const { paar, kleuren } = meting;
  if (!kleuren)
    return <span aria-hidden="true" className={styles.placeholder} />;
  const stijl: React.CSSProperties =
    paar.eigenschap === "outlineColor"
      ? {
          backgroundColor: kleuren.achtergrond,
          outline: `3px solid ${kleuren.voorgrond}`,
          outlineOffset: "-3px",
        }
      : { backgroundColor: kleuren.achtergrond, color: kleuren.voorgrond };
  return (
    <span aria-hidden="true" className={styles.voorbeeld} style={stijl}>
      <FormattedMessage id="toegankelijkheid.voorbeeld.tekst" />
    </span>
  );
};

/** Float-afronding mag nooit een falend paar laten slagen: de ratio wordt afgekapt, niet afgerond. */
const kapAf = (ratio: number) => Math.floor(ratio * 100) / 100;

/**
 * Publieke pagina die live toont of het actieve thema aan de contrastregels van WCAG 2.2 AA voldoet. Meet in de browser de
 * berekende stijlen van een vaste lijst kleurparen, dus ook wat via `var()`-ketens en `thema.stijl` binnenkomt.
 * De pagina rapporteert alleen en blokkeert niets, en is geen toegankelijkheidsverklaring.
 */
const ToegankelijkheidPage = () => {
  const intl = useIntl();
  const thema = useFrontendConfig().features?.theme;
  const probes = useRef<HTMLDivElement>(null);
  const [metingen, setMetingen] = useState<Meting[]>();
  const [gemetenOp] = useState(() => new Date());

  useLayoutEffect(() => {
    const wortel = probes.current;
    if (!wortel) return;
    setMetingen(
      PAREN.map((paar): Meting => {
        const element = wortel
          .querySelector(`[data-paar="${paar.id}"]`)
          ?.querySelector(paar.selector);
        const kleuren = element
          ? meetKleurpaar(element, paar.eigenschap ?? "color")
          : undefined;
        return {
          paar,
          kleuren,
          uitkomst: kleuren
            ? beoordeelContrast(
                kleuren.voorgrond,
                kleuren.achtergrond,
                paar.soort,
              )
            : undefined,
        };
      }),
    );
  }, [thema?.style]);

  const gemeten = metingen?.filter((m) => m.uitkomst) ?? [];
  const alleVoldoen =
    metingen !== undefined &&
    gemeten.length === metingen.length &&
    gemeten.every((m) => m.uitkomst?.voldoet);
  const getal = (n: number, max = 2, min = 0) =>
    intl.formatNumber(n, {
      minimumFractionDigits: min,
      maximumFractionDigits: max,
    });

  return (
    // Dezelfde begrenzing als de ingelogde pagina's: de maximumbreedte en zijruimte van het design system, niet zelf bepaald.
    <ResponsiveContent className="denhaag-page-content">
      <main className="denhaag-page-content__main">
        <PageGrid variant="medium">
          <header>
            <Heading size="h2">
              <FormattedMessage id="toegankelijkheid.title" />
            </Heading>
            <Paragraph>
              <FormattedMessage
                id="toegankelijkheid.bron"
                values={{
                  thema:
                    thema?.title ?? intl.formatMessage({ id: "app.appName" }),
                  datum: intl.formatDate(gemetenOp, {
                    dateStyle: "long",
                    timeStyle: "short",
                  }),
                }}
              />
            </Paragraph>
          </header>

          <div ref={probes} hidden aria-hidden="true">
            {PAREN.map((paar) => (
              <div key={paar.id} data-paar={paar.id}>
                {paar.probe}
              </div>
            ))}
          </div>

          <section aria-labelledby="toegankelijkheid-uitkomst">
            <Heading as="h2" size="h3" id="toegankelijkheid-uitkomst">
              <FormattedMessage id="toegankelijkheid.uitkomst.title" />
            </Heading>
            {!metingen ? (
              <Paragraph role="status">
                <FormattedMessage id="toegankelijkheid.meten" />
              </Paragraph>
            ) : (
              <>
                <Paragraph role="status">
                  <FormattedMessage
                    id={
                      alleVoldoen
                        ? "toegankelijkheid.samenvatting.voldoet"
                        : "toegankelijkheid.samenvatting.voldoetNiet"
                    }
                  />
                </Paragraph>
                <Paragraph>
                  <FormattedMessage id="toegankelijkheid.voorbeeld.toelichting" />
                </Paragraph>
                <div
                  className={styles.scroll}
                  role="region"
                  // eslint-disable-next-line -- een scrollgebied moet met het toetsenbord bereikbaar zijn (WCAG 2.1.1, axe scrollable-region-focusable).
                  tabIndex={0}
                  aria-labelledby="toegankelijkheid-tabel"
                >
                  <table className={styles.tabel}>
                    <caption id="toegankelijkheid-tabel">
                      <FormattedMessage id="toegankelijkheid.tabel.caption" />
                    </caption>
                    <thead>
                      <tr>
                        <th scope="col">
                          <FormattedMessage id="toegankelijkheid.tabel.paar" />
                        </th>
                        <th scope="col">
                          <FormattedMessage id="toegankelijkheid.tabel.voorbeeld" />
                        </th>
                        <th scope="col">
                          <FormattedMessage id="toegankelijkheid.tabel.gemeten" />
                        </th>
                        <th scope="col">
                          <FormattedMessage id="toegankelijkheid.tabel.vereist" />
                        </th>
                        <th scope="col">
                          <FormattedMessage id="toegankelijkheid.tabel.aaa" />
                        </th>
                        <th scope="col">
                          <FormattedMessage id="toegankelijkheid.tabel.resultaat" />
                        </th>
                      </tr>
                    </thead>
                    <tbody>
                      {metingen.map((meting) => {
                        const { paar, uitkomst, kleuren } = meting;
                        const voorgrond = kleuren && naarHex(kleuren.voorgrond);
                        const achtergrond =
                          kleuren && naarHex(kleuren.achtergrond);
                        return (
                          <tr
                            key={paar.id}
                            // De hele rij in de gemeten stijl van het paar; bij het focuspaar is de voorgrond de rand, geen tekst.
                            style={
                              kleuren
                                ? paar.eigenschap === "outlineColor"
                                  ? {
                                      backgroundColor: kleuren.achtergrond,
                                      outline: `3px solid ${kleuren.voorgrond}`,
                                      outlineOffset: "-3px",
                                    }
                                  : {
                                      backgroundColor: kleuren.achtergrond,
                                      color: kleuren.voorgrond,
                                    }
                                : undefined
                            }
                          >
                            <th scope="row">
                              <FormattedMessage
                                id={`toegankelijkheid.paar.${paar.id}`}
                              />
                            </th>
                            <td>
                              <div className={styles.kleuren}>
                                <Voorbeeld meting={meting} />
                                {voorgrond && achtergrond && (
                                  <span className={styles.waarden}>
                                    <span>
                                      <FormattedMessage
                                        id={
                                          paar.eigenschap === "outlineColor"
                                            ? "toegankelijkheid.kleur.focusrand"
                                            : "toegankelijkheid.kleur.voorgrond"
                                        }
                                      />
                                      {": "}
                                      <code>{voorgrond}</code>
                                    </span>
                                    <span>
                                      <FormattedMessage id="toegankelijkheid.kleur.achtergrond" />
                                      {": "}
                                      <code>{achtergrond}</code>
                                    </span>
                                  </span>
                                )}
                              </div>
                            </td>
                            {uitkomst ? (
                              <>
                                <td>{`${getal(kapAf(uitkomst.ratio), 2, 1)}:1`}</td>
                                <td>{`${getal(uitkomst.vereist, 1)}:1`}</td>
                                <td>
                                  {`${getal(uitkomst.vereistAAA, 1)}:1 (AAA)`}{" "}
                                  <FormattedMessage
                                    id={
                                      uitkomst.voldoetAAA
                                        ? "toegankelijkheid.aaa.haalt"
                                        : "toegankelijkheid.aaa.haaltNiet"
                                    }
                                  />
                                </td>
                                <td
                                  className={
                                    uitkomst.voldoet
                                      ? styles.voldoet
                                      : styles.faalt
                                  }
                                >
                                  <FormattedMessage
                                    id={
                                      uitkomst.voldoet
                                        ? "toegankelijkheid.resultaat.voldoet"
                                        : "toegankelijkheid.resultaat.voldoetNiet"
                                    }
                                  />
                                </td>
                              </>
                            ) : (
                              <td colSpan={4}>
                                <FormattedMessage id="toegankelijkheid.resultaat.onmeetbaar" />
                              </td>
                            )}
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              </>
            )}
          </section>

          <section>
            <Heading as="h2" size="h3">
              <FormattedMessage id="toegankelijkheid.methode.title" />
            </Heading>
            <Paragraph>
              <FormattedMessage id="toegankelijkheid.methode.text" />
            </Paragraph>
          </section>

          <section>
            <Heading as="h2" size="h3">
              <FormattedMessage id="toegankelijkheid.grens.title" />
            </Heading>
            <Paragraph>
              <FormattedMessage id="toegankelijkheid.grens.text" />
            </Paragraph>
            <Paragraph>
              <FormattedMessage
                id="toegankelijkheid.grens.verklaring"
                values={{
                  link: (chunks) =>
                    thema?.footer?.toegankelijkheid ? (
                      <Link href={thema.footer.toegankelijkheid}>{chunks}</Link>
                    ) : (
                      chunks
                    ),
                }}
              />
            </Paragraph>
          </section>

          <section>
            <Heading as="h2" size="h3">
              <FormattedMessage id="toegankelijkheid.nlds.title" />
            </Heading>
            <Paragraph>
              <FormattedMessage id="toegankelijkheid.nlds.text" />
            </Paragraph>
          </section>
        </PageGrid>
      </main>
    </ResponsiveContent>
  );
};

export default ToegankelijkheidPage;
