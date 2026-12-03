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

/**
 * PLACEHOLDER voor het DigiD-logo. Logius levert het officiële logo en bepaalt de gebruiksregels; vervang deze SVG door dat
 * bestand zodra het is geleverd. Decoratief: de naam "DigiD" staat al als zichtbare kop, dus de toegankelijke naam is gelijk.
 */
const DigidLogo = ({ className }: { className?: string }) => (
  <svg
    className={className}
    aria-hidden="true"
    focusable="false"
    viewBox="0 0 120 40"
    width="96"
    height="32"
    xmlns="http://www.w3.org/2000/svg"
  >
    <rect width="120" height="40" rx="4" fill="#e17000" />
    <text
      x="60"
      y="27"
      textAnchor="middle"
      fontFamily="sans-serif"
      fontSize="22"
      fontWeight="700"
      fill="#fff"
    >
      DigiD
    </text>
  </svg>
);

export default DigidLogo;
