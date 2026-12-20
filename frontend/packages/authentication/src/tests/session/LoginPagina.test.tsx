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
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { IntlProvider } from "react-intl";
import { LoginPagina } from "../../session/LoginPagina";

(
  globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }
).IS_REACT_ACT_ENVIRONMENT = true;

const BERICHTEN = {
  "auth.login.title": "Inloggen",
  "auth.login.knop": "Inloggen",
  "auth.login.kaart.digid": "Inloggen met DigiD",
  "auth.login.kaart.yivi": "Inloggen met Yivi",
  "auth.login.ondertitel.digid": "Laat zien wie u bent",
  "auth.login.digid.geen": "Geen DigiD?",
  "auth.login.digid.aanvragen": "Vraag DigiD aan",
  "auth.login.mislukt": "Inloggen is niet gelukt.",
};

// Bewaakt dat de pagina de NL Design System-componentklassen (Den Haag card-authentication en card-group) rendert
// in plaats van eigen kaart-CSS (#838): een terugval naar eigen markup laat deze test falen.
describe("LoginPagina", () => {
  let container: HTMLDivElement;
  let root: Root;

  beforeEach(() => {
    container = document.createElement("div");
    document.body.appendChild(container);
    root = createRoot(container);
  });

  afterEach(() => {
    act(() => root.unmount());
    container.remove();
  });

  const render = (middelen: string[], melding?: "mislukt") =>
    act(() =>
      root.render(
        <IntlProvider locale="nl" messages={BERICHTEN}>
          <LoginPagina
            sessie={
              {
                loginPad: "/oauth2/authorization",
                inlogmiddelen: middelen,
              } as never
            }
            melding={melding}
            navigeer={vi.fn()}
          />
        </IntlProvider>,
      ),
    );

  it("zet de kaarten in een denhaag-card-group", () => {
    render(["digid", "yivi"]);
    const groep = container.querySelector(".denhaag-card-group");
    expect(groep).not.toBeNull();
    expect(groep?.className).toContain("denhaag-card-group--responsive");
    expect(
      groep?.querySelectorAll(".denhaag-card-authentication"),
    ).toHaveLength(2);
  });

  it("rendert per kaart kop, knop en voor DigiD het logo en de voettekst met denhaag-klassen", () => {
    render(["digid"]);
    const kaart = container.querySelector(".denhaag-card-authentication")!;
    expect(
      kaart.querySelector(".denhaag-card-authentication__title")?.textContent,
    ).toBe("Inloggen met DigiD");
    expect(
      kaart.querySelector(".denhaag-card-authentication__subtitle")
        ?.textContent,
    ).toBe("Laat zien wie u bent");
    expect(
      kaart.querySelector(
        ".denhaag-card-authentication__logo .denhaag-image__image",
      ),
    ).not.toBeNull();
    expect(
      kaart.querySelector(
        ".denhaag-card-authentication__cta .denhaag-button-group",
      ),
    ).not.toBeNull();
    expect(
      kaart.querySelector(".denhaag-card-authentication__footer"),
    ).not.toBeNull();
  });

  // Den Haag-loginstory (gemeten, #834): paginatitel in de grootte van een tweede-niveaukop (31 px), niet die van een
  // eerste-niveaukop (44 px). De kop blijft semantisch een h1; alleen de grootte komt uit het kopniveau-2-token.
  it("geeft de h1 de kopgrootte van niveau 2 via een eigen klasse, zonder een vaste maat", () => {
    render(["digid"]);
    const kop = container.querySelector("h1")!;
    expect(kop.className).toMatch(/titel/);
  });

  it("toont geen kaarten zonder loginPad", () => {
    act(() =>
      root.render(
        <IntlProvider locale="nl" messages={BERICHTEN}>
          <LoginPagina
            sessie={{ inlogmiddelen: ["digid"] } as never}
            navigeer={vi.fn()}
          />
        </IntlProvider>,
      ),
    );
    expect(container.querySelector(".denhaag-card-authentication")).toBeNull();
  });

  it("toont een melding als alert", () => {
    render(["digid"], "mislukt");
    expect(container.querySelector('[role="alert"]')?.textContent).toContain(
      "Inloggen is niet gelukt.",
    );
  });
});
