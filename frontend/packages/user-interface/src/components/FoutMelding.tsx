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
import { FormattedMessage } from "react-intl";
import { Paragraph } from "@utrecht/component-library-react";
import { PortaalFout } from "@nl-portal/nl-portal-api";
import styles from "./FoutMelding.module.scss";

interface Props {
  fout: PortaalFout;
  /** Er is deeldata naast de fout: de melding zegt dan dat de gegevens onvolledig kunnen zijn. */
  onvolledig?: boolean;
}

/**
 * Toont een van de vier uitkomsten uit de fouttaxonomie (ADR 0028) met een eigen tekst. Draagt de fout een `correlatieId`, dan
 * staat dat er als referentienummer bij, in één klik te selecteren, zodat een melding aan de helpdesk koppelbaar is aan de
 * backendlogregel.
 */
const FoutMelding = ({ fout, onvolledig = false }: Props) => (
  <div role="alert" data-uitkomst={fout.uitkomst}>
    <Paragraph>
      <FormattedMessage id={`fout.${fout.uitkomst}`} />
      {onvolledig && (
        <>
          {" "}
          <FormattedMessage id="fout.onvolledig" />
        </>
      )}
    </Paragraph>
    {fout.correlatieId && (
      <Paragraph>
        <FormattedMessage id="fout.referentie" />{" "}
        <code className={styles["fout-melding__referentie"]}>
          {fout.correlatieId}
        </code>
      </Paragraph>
    )}
  </div>
);

export default FoutMelding;
