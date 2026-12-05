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
import { ReactElement } from "react";
import { expect, it } from "vitest";
import { render } from "@testing-library/react";
import { configureAxe } from "vitest-axe";

// Uitgeschakeld, met reden:
// - color-contrast: jsdom kent geen layout of kleuren, axe toetst contrast daar niet betrouwbaar
//   (WCAG 1.4.3 valt buiten deze controle; zie site/development/walkthrough-frontend.md).
// - heading-order: best practice, geen WCAG-succescriterium. De Alert van het ontwerpsysteem
//   rendert een vaste h4 en pagina's zetten secties als h3 onder de h1; de kopniveaus volgen
//   het ontwerp en zijn per pagina niet los te trekken (open punt, zie #710).
const axe = configureAxe({
  rules: {
    "color-contrast": { enabled: false },
    "heading-order": { enabled: false },
  },
});

/**
 * Registreert één test die de gerenderde UI door axe haalt en faalt bij elke overtreding.
 * Een testbestand heeft er één regel voor nodig: `itIsAccessible(() => <MijnComponent />)`.
 * `ready` wacht op asynchrone inhoud (bijvoorbeeld een GraphQL-mock) voordat axe draait.
 */
export const itIsAccessible = (
  ui: () => ReactElement,
  ready?: () => Promise<unknown>,
) =>
  it("heeft geen toegankelijkheidsfouten (axe)", async () => {
    const { container } = render(ui());
    await ready?.();
    const { violations } = await axe(container);

    expect(
      violations.map(
        ({ id, help, nodes }) =>
          `${id}: ${help} (${nodes.map((node) => node.html.slice(0, 120)).join(" | ")})`,
      ),
    ).toEqual([]);
  });
