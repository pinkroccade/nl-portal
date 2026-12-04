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

import digidLogo from "./assets/digid-logo.png?inline";

/**
 * Het DigiD-logo (299 px, getoond op 80 px), aangeleverd door de opdrachtgever. De herkomst (Logius-set) en de gebruiksregels
 * van Logius zijn nog niet door ons vastgelegd (zie #834). Inline (data-URI), zodat de bibliotheekbuild geen los bestand nodig
 * heeft; de CSP staat `img-src data:` toe. Decoratief: de naam "DigiD" staat al als zichtbare kop, dus de alt is leeg.
 */
const DigidLogo = ({ className }: { className?: string }) => (
  <img className={className} src={digidLogo} alt="" width="80" height="80" />
);

export default DigidLogo;
