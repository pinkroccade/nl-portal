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
import { config } from "../constants/config";

/** De naam van de eerste lege of ontbrekende variabele, of undefined als de configuratie compleet is. */
const verifyConfig = (): string | undefined => {
  const ontbrekend = (["GRAPHQL_URI", "REST_URI"] as const).find(
    (naam) => !config[naam],
  );

  if (ontbrekend) {
    console.error(`${ontbrekend} is not set`);
  }

  return ontbrekend;
};

export default verifyConfig;
