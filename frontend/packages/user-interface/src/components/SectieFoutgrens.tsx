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
import { Component, ReactNode } from "react";
import { FormattedMessage } from "react-intl";
import { Paragraph } from "@utrecht/component-library-react";

interface Props {
  children: ReactNode;
  /** Vertaal-id van de melding; standaard `section.error`. */
  meldingId?: string;
}

interface State {
  fout: boolean;
}

/** Een error boundary per sectie: een fout in één onderdeel laat de rest van de pagina staan en toont een zichtbare melding (`role="alert"`). */
class SectieFoutgrens extends Component<Props, State> {
  state: State = { fout: false };

  static getDerivedStateFromError(): State {
    return { fout: true };
  }

  render() {
    if (!this.state.fout) return this.props.children;

    return (
      <div role="alert">
        <Paragraph>
          <FormattedMessage id={this.props.meldingId ?? "section.error"} />
        </Paragraph>
      </div>
    );
  }
}

export default SectieFoutgrens;
