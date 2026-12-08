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
import { describe, it, expect, vi, afterEach } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { IntlProvider } from "react-intl";
import { createMemoryRouter, Outlet, RouterProvider } from "react-router";
import { MockedProvider } from "@apollo/client/testing/react";
import {
  DoDirectPaymentDocument,
  TaakSoort,
  TaakV2,
} from "@nl-portal/nl-portal-api";
import { LocaleContext } from "@nl-portal/nl-portal-localization";
import Task from "../../components/Task";
import AppContext from "../../contexts/AppContext";

const messages = {
  "task.ogonebetaling.button": "Betalen",
  "task.ogonebetaling.niet-beschikbaar":
    "Betalen is op dit moment niet beschikbaar.",
  "task.url.button": "Naar de taak",
  "task.url.nieuwVenster": "(opent in een nieuw venster)",
  "fout.onverwacht": "Er is iets misgegaan. Probeer het later opnieuw.",
};

const betaalTaak = {
  id: "taak-1",
  titel: "Leges betalen",
  soort: TaakSoort.Ogonebetaling,
  koppeling: { value: null, registratie: "ZAAK" },
  ogonebetaling: {
    bedrag: 12.5,
    pspid: "psp",
    betaalkenmerk: "kenmerk",
  },
} as unknown as TaakV2;

const urlTaak = {
  id: "taak-2",
  titel: "Document uploaden",
  soort: TaakSoort.Url,
  koppeling: { value: null, registratie: "ZAAK" },
  url: { uri: "https://extern.example.com/taak" },
} as unknown as TaakV2;

const verwachteReturnUrl = () => {
  const url = new URL(window.location.href);
  url.searchParams.set("type", "ogone");
  url.searchParams.set("category", "psp");
  return url.href;
};

const betaalMock = (redirectUrl: string) => ({
  request: {
    query: DoDirectPaymentDocument,
    variables: {
      amount: 12.5,
      identifier: "psp",
      orderId: "taak-1",
      reference: "kenmerk",
      langId: "nl_NL",
      returnUrl: verwachteReturnUrl(),
    },
  },
  result: {
    data: {
      doDirectPayment: { redirectUrl, __typename: "DoDirectPaymentResponse" },
    },
  },
});

const renderTaak = (
  modules: unknown,
  task: TaakV2 = betaalTaak,
  mocks: unknown[] = [],
) => {
  const paths = {
    task: (id: string) => `/taken/${id}`,
  };
  const router = createMemoryRouter([
    {
      path: "/",
      element: <Outlet context={{ paths }} />,
      children: [{ index: true, element: <Task task={task} /> }],
    },
  ]);

  return render(
    <MockedProvider mocks={mocks}>
      <IntlProvider locale="nl" messages={messages} onError={() => {}}>
        <LocaleContext.Provider
          value={{
            currentLocale: "nl-NL",
            supportedLocales: ["nl-NL"],
            hrefLang: "nl",
            setCurrentLocale: () => {},
          }}
        >
          <AppContext.Provider value={{ features: { modules } } as never}>
            <RouterProvider router={router} />
          </AppContext.Provider>
        </LocaleContext.Provider>
      </IntlProvider>
    </MockedProvider>,
  );
};

describe("Task met een betaling", () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("toont de betaalknop als de module payment-direct aan staat", () => {
    renderTaak({ "payment-direct": { enabled: true } });

    expect(screen.getByRole("button", { name: "Betalen" })).toBeTruthy();
  });

  it("toont een neutrale tekst in plaats van de knop als de module uit staat", () => {
    renderTaak({ "payment-direct": { enabled: false } });

    expect(screen.queryByRole("button", { name: "Betalen" })).toBeNull();
    expect(
      screen.getByText("Betalen is op dit moment niet beschikbaar."),
    ).toBeTruthy();
  });

  it("verbergt de knop ook als de modulelijst de module niet noemt", () => {
    renderTaak({});

    expect(screen.queryByRole("button", { name: "Betalen" })).toBeNull();
  });

  it("toont een foutmelding als de betaalmutatie faalt", async () => {
    const mislukteBetaling = {
      request: {
        query: DoDirectPaymentDocument,
        variables: {
          amount: 12.5,
          identifier: "psp",
          orderId: "taak-1",
          reference: "kenmerk",
          langId: "nl_NL",
          returnUrl: verwachteReturnUrl(),
        },
      },
      result: {
        data: null,
        errors: [
          {
            message: "Betaalprovider niet bereikbaar",
            extensions: { code: "KOPPELING_FOUT" },
          },
        ],
      },
    };
    renderTaak({ "payment-direct": { enabled: true } }, betaalTaak, [
      mislukteBetaling,
    ]);
    expect(screen.queryByRole("alert")).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Betalen" }));

    const melding = await screen.findByRole("alert");
    expect(melding.getAttribute("data-uitkomst")).toBe("koppelingsfout");
  });

  it("toont een onverwachte fout en navigeert niet bij een onveilige redirectUrl", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {});
    const hrefVoor = window.location.href;
    renderTaak({ "payment-direct": { enabled: true } }, betaalTaak, [
      betaalMock("javascript:alert(1)"),
    ]);

    fireEvent.click(screen.getByRole("button", { name: "Betalen" }));

    const melding = await screen.findByRole("alert");
    expect(melding.getAttribute("data-uitkomst")).toBe("onverwacht");
    expect(window.location.href).toBe(hrefVoor);
  });
});

describe("Task met een URL", () => {
  it("geeft de link een toegankelijke naam met de melding over het nieuwe venster", () => {
    renderTaak({}, urlTaak);

    const link = screen.getByRole("link", {
      name: /Naar de taak.*nieuw venster/,
    });
    expect(link.getAttribute("href")).toBe("https://extern.example.com/taak");
    expect(link.getAttribute("target")).toBe("_blank");
    expect(link.getAttribute("rel")).toBe("noopener noreferrer");
  });

  it("toont de zichtbare tekst en houdt het chevron-icoon buiten de naam", () => {
    renderTaak({}, urlTaak);

    const link = screen.getByRole("link", { name: /Naar de taak/ });
    expect(link).toHaveTextContent("Naar de taak");
    const icoon = link.querySelector("svg");
    expect(icoon?.getAttribute("aria-hidden")).toBe("true");
  });
});
