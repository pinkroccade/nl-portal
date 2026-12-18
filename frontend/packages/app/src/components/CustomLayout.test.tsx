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
import { createElement, type ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { IntlProvider } from "react-intl";
import { describe, expect, it, vi } from "vitest";

const layoutProps = vi.hoisted(() => ({
  footerData: undefined as
    | { legalData?: { label: string; href: string }[]; contactData?: unknown }
    | undefined,
  headerLogo: undefined as
    { children: ReactElement; "aria-label"?: string } | undefined,
}));

vi.mock("@nl-portal/nl-portal-user-interface", async (importOriginal) => {
  return {
    ...(await importOriginal<object>()),
    Layout: (props: {
      headerLogo: typeof layoutProps.headerLogo;
      footerData: typeof layoutProps.footerData;
    }) => {
      layoutProps.headerLogo = props.headerLogo;
      layoutProps.footerData = props.footerData;
      return null;
    },
  };
});

import { AppContext } from "@nl-portal/nl-portal-user-interface";
import CustomLayout from "./CustomLayout";

const messages = new Proxy(
  {
    "app.appName": "NL Portal App",
    "footer.legal.privacy": "Privacy",
    "footer.contact.telefoon": "Bel ons",
  } as Record<string, string>,
  {
    get: (doel, sleutel: string) => doel[sleutel] ?? sleutel,
  },
);

const rendeer = (logo?: string, footer?: Record<string, string>) => {
  renderToStaticMarkup(
    createElement(
      IntlProvider,
      { locale: "nl", messages, onError: () => {} },
      createElement(
        AppContext.Provider,
        { value: { features: { theme: { logo, footer } } } as never },
        createElement(CustomLayout),
      ),
    ),
  );
  return layoutProps.headerLogo!;
};

describe("CustomLayout logo", () => {
  it("toont het tenantlogo als decoratief beeld in een link met een toegankelijke naam", () => {
    const logo = rendeer("https://gemeente-a.nl/logo.svg");

    expect(renderToStaticMarkup(logo.children)).toContain('alt=""');
    expect(logo["aria-label"]).toBe("NL Portal App");
  });

  it("toont bij ontbrekend tenantlogo de terugval als decoratief beeld", () => {
    const logo = rendeer(undefined);

    expect(renderToStaticMarkup(logo.children)).toContain('alt=""');
    expect(logo["aria-label"]).toBe("NL Portal App");
  });
});

describe("CustomLayout footer", () => {
  it("toont de footerlinks uit het thema van de tenant", () => {
    rendeer(undefined, {
      privacy: "https://gemeente-a.nl/privacy",
      telefoon: "tel:+31701234567",
    });

    expect(layoutProps.footerData?.legalData).toEqual([
      { label: "Privacy", href: "https://gemeente-a.nl/privacy" },
    ]);
    expect(layoutProps.footerData?.contactData).toMatchObject({
      links: [{ label: "Bel ons", href: "tel:+31701234567" }],
    });
  });

  it("toont geen footer als de tenant geen footerlinks heeft", () => {
    rendeer(undefined, undefined);

    expect(layoutProps.footerData).toBeUndefined();
  });
});
