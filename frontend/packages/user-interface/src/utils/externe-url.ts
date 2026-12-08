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

/**
 * Geeft een URL uit een API-antwoord alleen terug als de browser er veilig heen mag: absoluut, `https:` (`http:` alleen
 * voor localhost), zonder gebruikersnaam of wachtwoord. Anders `undefined`. `parameters` komen via `searchParams` erbij.
 * Vervolg (backend): de BFF toetst de host van deze URL's tegen de tenantconfiguratie; een host-allowlist hoort hier niet.
 */
export const veiligeExterneUrl = (
  url: string,
  parameters?: Record<string, string>,
): URL | undefined => {
  let geparsed: URL;
  try {
    geparsed = new URL(url);
  } catch {
    return undefined;
  }
  const hostnaam = geparsed.hostname;
  const lokaal =
    hostnaam === "localhost" ||
    hostnaam === "127.0.0.1" ||
    hostnaam.endsWith(".localhost");
  const toegestaan =
    geparsed.protocol === "https:" || (geparsed.protocol === "http:" && lokaal);
  if (!toegestaan || geparsed.username !== "" || geparsed.password !== "") {
    return undefined;
  }
  Object.entries(parameters ?? {}).forEach(([naam, waarde]) =>
    geparsed.searchParams.set(naam, waarde),
  );
  return geparsed;
};
