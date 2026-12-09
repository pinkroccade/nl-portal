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
import { isValidElement } from "react";
import { describe, expect, it } from "vitest";
import { AfvalPage, ModuleGate } from "@nl-portal/nl-portal-user-interface";
import { menuItems } from "./menu-items";
import { paths } from "./paths";
import { routes } from "./routes";

// De bedrading van Mijn afval (#933): de gedragstests van de verbergregels staan in de user-interface; hier staat vast dat de app
// ze ook aanzet.
describe("Mijn afval in de app", () => {
  it("zet het menu-item in een eigen groep tussen Mijn zaken en het account", () => {
    const groepen = menuItems.map((groep) =>
      groep.map((item) => item.titleTranslationKey),
    );

    expect(groepen).toEqual([
      ["overview"],
      ["tasks", "messages", "cases"],
      ["afval"],
      ["account"],
    ]);
  });

  it("verbergt het menu-item bij een uitgeschakelde module en voor een bedrijf", () => {
    const item = menuItems.flat().find((i) => i.path === paths.afval);

    expect(item).toMatchObject({ module: "afval", alleenBurger: true });
  });

  it("geeft de route een breadcrumb en zet de pagina achter dezelfde regels", () => {
    const route = routes.find((r) => r.path === paths.afval);
    const pagina = route?.children?.[0];

    expect(route?.handle).toEqual({ label: "breadcrumb.afval" });
    expect(pagina?.handle).toEqual({ label: "breadcrumb.afval" });
    const element = pagina?.element;
    expect(isValidElement(element)).toBe(true);
    if (
      !isValidElement<{
        module: string;
        alleenBurger: boolean;
        children: unknown;
      }>(element)
    )
      return;
    expect(element.type).toBe(ModuleGate);
    expect(element.props).toMatchObject({
      module: "afval",
      alleenBurger: true,
    });
    expect(
      isValidElement(element.props.children) && element.props.children.type,
    ).toBe(AfvalPage);
  });
});
