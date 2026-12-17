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
import type { GetZakenQuery } from "@nl-portal/nl-portal-api";
import {
  STANDAARD_BERICHTEN,
  type OnvolledigBerichten,
} from "../components/OnvolledigMelding";

/**
 * De bronnen die niet antwoordden of de lijst die afgekapt is (meer zaken dan we kunnen tonen): een zakenlijst is dan onvolledig en de
 * pagina meldt dat (#1102, #1291). Selector voor `useModuleQuery`.
 */
export const onvolledigUitZaken = (data: GetZakenQuery) => ({
  ontbrekendeBronnen: data.getZaken.ontbrekendeBronnen,
  afgekapt: data.getZaken.afgekapt,
});

/** De schermteksten van de melding "onvolledig" voor zaken (`zaken.onvolledig.*`). */
export const ZAKEN_ONVOLLEDIG: OnvolledigBerichten = {
  ...STANDAARD_BERICHTEN,
  titel: "zaken.onvolledig.title",
  tekstEen: "zaken.onvolledig.text.een",
  tekstMeer: "zaken.onvolledig.text.meer",
  tekstAfgekapt: "zaken.onvolledig.text.afgekapt",
  opnieuw: "zaken.opnieuw",
  referentienummer: "zaken.fout.referentienummer",
};
