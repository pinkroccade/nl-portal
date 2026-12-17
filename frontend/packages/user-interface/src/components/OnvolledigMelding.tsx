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
import { FormattedMessage, useIntl } from "react-intl";
import { Button } from "@gemeente-denhaag/button";
import { Paragraph } from "@utrecht/component-library-react";
import type { Onvolledig } from "../utils/onvolledig";
import styles from "./OnvolledigMelding.module.scss";

/** De vertaalsleutels van de melding; een module met eigen schermteksten (bijvoorbeeld `zaken.onvolledig.*`) geeft ze hier door. */
export interface OnvolledigBerichten {
  /** Titel, zonder invulvelden. */
  titel: string;
  /** Tekst bij één ontbrekende bron, met het invulveld `{bron}`. */
  tekstEen: string;
  /** Tekst bij meer ontbrekende bronnen, met het invulveld `{bronnen}`. */
  tekstMeer: string;
  /** Tekst bij een afgekapte lijst zonder ontbrekende bron. */
  tekstAfgekapt: string;
  /** Tekst van de knop. */
  opnieuw: string;
  /** Regel met het referentienummer, met het invulveld `{referentienummer}`. */
  referentienummer: string;
}

export const STANDAARD_BERICHTEN: OnvolledigBerichten = {
  titel: "onvolledig.title",
  tekstEen: "onvolledig.text.een",
  tekstMeer: "onvolledig.text.meer",
  tekstAfgekapt: "onvolledig.text.afgekapt",
  opnieuw: "onvolledig.opnieuw",
  referentienummer: "onvolledig.referentienummer",
};

interface Props {
  onvolledig: Onvolledig;
  /** Haalt de gegevens opnieuw op; zonder dit is er geen knop. */
  onOpnieuw?: () => void;
  berichten?: OnvolledigBerichten;
}

/**
 * De ene melding voor "onvolledig" (ADR 0028, aanvulling #1116): wat de inwoner ziet klopt, maar is mogelijk niet compleet.
 * Een waarschuwing en geen fout: `role="status"` (WCAG 2.2 4.1.3 statusbericht), dus hulpsoftware leest hem voor zonder dat de
 * focus verplaatst. `role="alert"` is hier bewust niet gebruikt: de inwoner hoeft niet direct te reageren, en de data is er.
 * De focus blijft waar hij was; alleen de knop is bereikbaar met Tab, in DOM-volgorde vóór de lijst.
 */
const OnvolledigMelding = ({
  onvolledig,
  onOpnieuw,
  berichten = STANDAARD_BERICHTEN,
}: Props) => {
  const intl = useIntl();
  const labels = onvolledig.ontbrekendeBronnen.map((bron) => bron.bronlabel);
  const referenties = [
    ...new Set(
      onvolledig.ontbrekendeBronnen.flatMap((bron) =>
        bron.correlatieId ? [bron.correlatieId] : [],
      ),
    ),
  ];

  let tekstId = berichten.tekstAfgekapt;
  if (labels.length === 1) tekstId = berichten.tekstEen;
  else if (labels.length > 1) tekstId = berichten.tekstMeer;

  return (
    <div
      role="status"
      data-onvolledig={labels.length > 0 ? "bronnen" : "afgekapt"}
      className={styles["onvolledig-melding"]}
    >
      <Paragraph>
        <strong>
          <FormattedMessage id={berichten.titel} />
        </strong>
      </Paragraph>
      <Paragraph>
        <FormattedMessage
          id={tekstId}
          values={{
            bron: labels[0],
            bronnen: intl.formatList(labels, { type: "conjunction" }),
          }}
        />
      </Paragraph>
      {labels.length > 0 && onvolledig.afgekapt && (
        <Paragraph>
          <FormattedMessage id={berichten.tekstAfgekapt} />
        </Paragraph>
      )}
      {referenties.map((referentie) => (
        <Paragraph key={referentie}>
          <FormattedMessage
            id={berichten.referentienummer}
            values={{
              referentienummer: (
                <code className={styles["onvolledig-melding__referentie"]}>
                  {referentie}
                </code>
              ),
            }}
          />
        </Paragraph>
      ))}
      {onOpnieuw && (
        <Button type="button" variant="secondary-action" onClick={onOpnieuw}>
          <FormattedMessage id={berichten.opnieuw} />
        </Button>
      )}
    </div>
  );
};

export default OnvolledigMelding;
