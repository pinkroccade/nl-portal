/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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

export interface ModuleFoutCallbacks {
  /** Een query of mutatie gaf `extensions.code = MODULE_NOT_AVAILABLE`; `module` is de naam uit `extensions.module`, als de backend die meldt. */
  onModuleNietBeschikbaar?: (module?: string) => void;
  /** Het verzoek mislukte zonder GraphQL-antwoord (netwerkfout, time-out, 5xx). */
  onNetwerkfout?: () => void;
}

export const MODULE_NOT_AVAILABLE = "MODULE_NOT_AVAILABLE";

/**
 * Herkent `MODULE_NOT_AVAILABLE` en netwerkfouten en meldt ze, zodat de frontend de module als uit markeert en de configuratie
 * opnieuw ophaalt. De link verandert niets aan het resultaat: de fout bereikt de aanroeper ongewijzigd. De callbacks worden bij
 * elke fout opnieuw opgevraagd, zodat een nieuwe render niet de link hoeft te vervangen.
 */
export const maakModuleFoutLink = (
  callbacks: () => ModuleFoutCallbacks,
): ErrorLink =>
  new ErrorLink(({ error }) => {
    const { onModuleNietBeschikbaar, onNetwerkfout } = callbacks();

    if (CombinedGraphQLErrors.is(error)) {
      const modules = error.errors
        .filter((fout) => fout.extensions?.code === MODULE_NOT_AVAILABLE)
        .map((fout) => fout.extensions?.module);

      modules.forEach((module) => {
        onModuleNietBeschikbaar?.(
          typeof module === "string" ? module : undefined,
        );
      });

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
