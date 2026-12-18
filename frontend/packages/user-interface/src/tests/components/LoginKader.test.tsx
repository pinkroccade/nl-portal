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
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { IntlProvider } from "react-intl";
import { LoginKop, LoginVoet } from "../../components/LoginKader";
import FrontendConfigContext from "../../contexts/FrontendConfigContext";
import type { FooterLinks } from "../../utils/footer";

(
  globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }
).IS_REACT_ACT_ENVIRONMENT = true;

const BERICHTEN = {
  "app.appName": "Mijn Portaal",
  "footer.legal.privacy": "Privacy",
  "footer.legal.voorwaarden": "Voorwaarden",
  "footer.legal.proclaimer": "Proclaimer",
  "footer.legal.toegankelijkheid": "Toegankelijkheid",
  "footer.legal.cookies": "Cookies",
};

const metFooter = (footer: FooterLinks | undefined) =>
  ({
    features: { theme: { footer } },
    markeerModuleUit: () => {},
    ververs: () => Promise.resolve(),
  }) as never;

describe("LoginKader", () => {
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

  const render = (kinderen: React.ReactNode, footer?: FooterLinks) =>
    act(() =>
      root.render(
        <IntlProvider locale="nl" messages={BERICHTEN} onError={() => {}}>
          <FrontendConfigContext.Provider value={metFooter(footer)}>
            {kinderen}
          </FrontendConfigContext.Provider>
        </IntlProvider>,
      ),
    );

  it("toont in de kop het logo als link naar de startpagina", () => {
    render(<LoginKop logo={<img src="logo.png" alt="Logo" />} />);

    const link = container.querySelector('a[href="/"]');
    expect(link?.getAttribute("aria-label")).toBe("Mijn Portaal");
    expect(link?.querySelector("img")).not.toBeNull();
  });

  it("toont in de voet alleen de ingestelde juridische links met hun url", () => {
    render(<LoginVoet />, {
      privacy: "https://voorbeeld.nl/privacy",
      cookies: "https://voorbeeld.nl/cookies",
      telefoon: "tel:+31701234567",
    });

    const links = [...container.querySelectorAll("footer a")].map((a) => [
      a.textContent,
      a.getAttribute("href"),
    ]);
    expect(links).toEqual([
      ["Privacy", "https://voorbeeld.nl/privacy"],
      ["Cookies", "https://voorbeeld.nl/cookies"],
    ]);
  });

  it("toont geen voet als de tenant geen footerlinks heeft", () => {
    render(<LoginVoet />, undefined);

    expect(container.querySelector("footer")).toBeNull();
  });
});
