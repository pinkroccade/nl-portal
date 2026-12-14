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
import { CombinedGraphQLErrors } from "@apollo/client";
import { ErrorLink } from "@apollo/client/link/error";
import { FOUTCODE_UITKOMST, vertaalFout } from "./fout-taxonomie";

export interface ModuleFoutCallbacks {
  /** Een query of mutatie gaf `extensions.code = MODULE_NOT_AVAILABLE`; `module` is de naam uit `extensions.module`, als de backend die meldt. */
  onModuleNietBeschikbaar?: (module?: string) => void;
  /** Een bronsysteem werkt niet (`KOPPELING_FOUT` en verwante codes); de modulestatus hoort direct te verversen. */
  onKoppelingsfout?: () => void;
  /** De sessie is verlopen: HTTP 401, een HTTP-403 van de origin-/CSRF-controle van de BFF op GraphQL of `UNAUTHENTICATED`. */
  onSessieVerlopen?: () => void;
  /** Het verzoek mislukte zonder GraphQL-antwoord (netwerkfout, time-out, 5xx). */
  onNetwerkfout?: () => void;
}

export const MODULE_NOT_AVAILABLE = "MODULE_NOT_AVAILABLE";

/**
 * Vertaalt elke fout met de fouttaxonomie (ADR 0028) en meldt de uitkomsten die een globale reactie vragen: een verlopen sessie,
 * een module die er niet (meer) is en een koppelingsfout of netwerkfout die de modulestatus ververst. De link verandert niets
 * aan het resultaat: de fout bereikt de aanroeper ongewijzigd en `useModuleQuery` toont hem. De callbacks worden bij elke fout
 * opnieuw opgevraagd, zodat een nieuwe render niet de link hoeft te vervangen.
 */
export const maakModuleFoutLink = (
  callbacks: () => ModuleFoutCallbacks,
): ErrorLink =>
  new ErrorLink(({ error }) => {
    const {
      onModuleNietBeschikbaar,
      onKoppelingsfout,
      onSessieVerlopen,
      onNetwerkfout,
    } = callbacks();
    const { uitkomst } = vertaalFout(error);

    if (uitkomst === "sessie-verlopen") {
      onSessieVerlopen?.();
      return;
    }

    if (CombinedGraphQLErrors.is(error)) {
      error.errors
        .filter(
          (fout) =>
            FOUTCODE_UITKOMST[String(fout.extensions?.code)] ===
            "module-niet-beschikbaar",
        )
        .forEach((fout) => {
          const module = fout.extensions?.module;
          onModuleNietBeschikbaar?.(
            typeof module === "string" ? module : undefined,
          );
        });
      if (uitkomst === "koppelingsfout") onKoppelingsfout?.();
      return;
    }

    onNetwerkfout?.();
  });

/** Houdt de nieuwste callbacks vast voor een link die één keer wordt gemaakt. */
export class ModuleFoutCallbackHouder {
  private callbacks: ModuleFoutCallbacks = {};

  zet(callbacks: ModuleFoutCallbacks) {
    this.callbacks = callbacks;
  }

  huidig(): ModuleFoutCallbacks {
    return this.callbacks;
  }
}
