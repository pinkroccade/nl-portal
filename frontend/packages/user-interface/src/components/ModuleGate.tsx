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
import { ReactNode, useContext } from "react";
import { FormattedMessage } from "react-intl";
import { Paragraph } from "@utrecht/component-library-react";
import useModule from "../hooks/useModule";
import UserContext from "../contexts/UserContext";

interface Props {
  /** De modulenaam zoals de backend hem in `modules` meldt, bijvoorbeeld `openklant`. */
  module: string;
  children?: ReactNode;
  /** Wat er staat als de module uit staat; standaard niets. Voor een route bijvoorbeeld een verwijzing naar de pagina-niet-gevonden. */
  fallback?: ReactNode;
  /** Alleen voor een burger: bij een bedrijf (eHerkenning, KvK) verdwijnt het onderdeel ook als de module aan staat. */
  alleenBurger?: boolean;
}

/**
 * Toont `children` alleen als de module aan staat. Staat hij uit, dan verdwijnt het onderdeel; is hij `degraded`, dan blijft het
 * onderdeel staan met een melding "tijdelijk niet beschikbaar" die hulpsoftware voorleest (`role="status"`), nooit stil weggelaten.
 */
const ModuleGate = ({
  module,
  children,
  fallback = null,
  alleenBurger = false,
}: Props) => {
  const { enabled, degraded } = useModule(module);
  const { isPersoon } = useContext(UserContext);

  if (!enabled || (alleenBurger && !isPersoon)) return <>{fallback}</>;

  return (
    <>
      {degraded && (
        <div role="status" data-module={module}>
          <Paragraph>
            <strong>
              <FormattedMessage id="module.unavailable" />
            </strong>{" "}
            <FormattedMessage id="module.unavailable.text" />
          </Paragraph>
        </div>
      )}
      {children}
    </>
  );
};

export default ModuleGate;
