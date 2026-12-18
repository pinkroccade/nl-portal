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
import type { IntlShape } from "react-intl";

/**
 * De ondertitel "Bekijk alle zaken" boven een voorbeeldlijst van zaken (#1291, P-17). Bij een volledige lijst staat het totaal erin, maar
 * alleen als er meer is dan het voorbeeld laat zien. Bij een onvolledige lijst is het totaal een bovengrens of onbekend: dan staat er
 * geen getal. Zonder meer dan het voorbeeld is er geen ondertitel.
 */
export const zakenMeerLink = (
  intl: IntlShape,
  totaal: number | undefined,
  voorvertoning: number,
  onvolledig: boolean,
): string | undefined => {
  if (!totaal || totaal <= voorvertoning) return undefined;
  return onvolledig
    ? intl.formatMessage({ id: "casesList.viewAllZonderAantal" })
    : intl.formatMessage({ id: "casesList.viewAll" }, { total: totaal });
};

/**
 * De ondertitel boven een voorbeeld van zaken zonder totaal (de themapagina): is het voorbeeld vol, dan kunnen er meer zijn en verwijst
 * de kop naar de volledige lijst.
 */
export const zakenVoorbeeldLink = (
  intl: IntlShape,
  aantal: number,
  voorvertoning: number,
): string | undefined =>
  aantal >= voorvertoning
    ? intl.formatMessage({ id: "casesList.viewAllZonderAantal" })
    : undefined;
