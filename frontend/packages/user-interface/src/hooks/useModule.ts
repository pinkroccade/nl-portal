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
import { useContext } from "react";
import AppContext from "../contexts/AppContext";
import { ModuleToestand, moduleToestand } from "../utils/frontend-config";

/**
 * De toestand van een backendmodule voor de tenant, gelezen uit `features.modules` van de `AppContext` (de uitkomst van
 * `GET /api/public/frontend`).
 *
 * - `enabled`: de module is bruikbaar voor de tenant; zo niet, dan hoort het onderdeel te verdwijnen.
 * - `degraded`: de module staat aan maar is verstoord; het onderdeel blijft staan met de melding "tijdelijk niet beschikbaar".
 * - `status`: `up`, `degraded` of `unknown`.
 *
 * Een module die ontbreekt in de lijst geldt als uit (fail-closed). Voor een onderdeel op de pagina gebruik je liefst
 * `<ModuleGate>`, dat dit gedrag al inbouwt; deze hook is voor logica zoals een query die met `skip` overgeslagen wordt.
 */
export const useModule = (naam: string): ModuleToestand => {
  const { features } = useContext(AppContext);

  return moduleToestand(features, naam);
};

export default useModule;
