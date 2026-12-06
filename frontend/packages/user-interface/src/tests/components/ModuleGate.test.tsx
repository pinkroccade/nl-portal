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
import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { IntlProvider } from "react-intl";
import { axe } from "vitest-axe";
import AppContext from "../../contexts/AppContext";
import ModuleGate from "../../components/ModuleGate";
import SectieFoutgrens from "../../components/SectieFoutgrens";
import { FrontendModule } from "../../utils/frontend-config";

const messages = {
  "module.unavailable": "Tijdelijk niet beschikbaar",
  "module.unavailable.text": "Probeer het later opnieuw.",
  "section.error": "Dit onderdeel kan niet worden getoond.",
};

const renderGate = (modules: Record<string, FrontendModule> | undefined) =>
  render(
    <IntlProvider locale="nl" messages={messages} onError={() => {}}>
      <AppContext.Provider value={{ features: { modules } } as never}>
        <ModuleGate module="openklant">
          <p>inhoud van de module</p>
        </ModuleGate>
      </AppContext.Provider>
    </IntlProvider>,
  );

describe("ModuleGate", () => {
  it("toont het onderdeel als de module aan staat", () => {
    renderGate({ openklant: { enabled: true, status: "up" } });

    expect(screen.getByText("inhoud van de module")).toBeVisible();
    expect(screen.queryByRole("status")).not.toBeInTheDocument();
  });

  it("verbergt het onderdeel als de module uit staat", () => {
    renderGate({ openklant: { enabled: false, status: "unknown" } });

    expect(screen.queryByText("inhoud van de module")).not.toBeInTheDocument();
    expect(screen.queryByRole("status")).not.toBeInTheDocument();
  });

  it("verbergt het onderdeel als de modulelijst de module niet noemt (fail-closed)", () => {
    renderGate({});

    expect(screen.queryByText("inhoud van de module")).not.toBeInTheDocument();
  });

  it("verbergt het onderdeel zonder modulelijst", () => {
    renderGate(undefined);

    expect(screen.queryByText("inhoud van de module")).not.toBeInTheDocument();
  });

  it("toont bij degraded het onderdeel met een melding die hulpsoftware kan voorlezen", async () => {
    const { container } = renderGate({
      openklant: { enabled: true, status: "degraded" },
    });

    expect(screen.getByText("inhoud van de module")).toBeVisible();
    expect(screen.getByRole("status")).toHaveTextContent(
      "Tijdelijk niet beschikbaar",
    );
    expect((await axe(container)).violations).toHaveLength(0);
  });

  it("leest een module zonder status als up", () => {
    renderGate({ openklant: { enabled: true } });

    expect(screen.getByText("inhoud van de module")).toBeVisible();
    expect(screen.queryByRole("status")).not.toBeInTheDocument();
  });
});

describe("ModuleGate met fallback", () => {
  it("toont de fallback in plaats van het onderdeel als de module uit staat", () => {
    render(
      <IntlProvider locale="nl" messages={messages} onError={() => {}}>
        <AppContext.Provider
          value={
            { features: { modules: { zaken: { enabled: false } } } } as never
          }
        >
          <ModuleGate module="zaken" fallback={<p>elders</p>}>
            <p>inhoud van de module</p>
          </ModuleGate>
        </AppContext.Provider>
      </IntlProvider>,
    );

    expect(screen.getByText("elders")).toBeVisible();
    expect(screen.queryByText("inhoud van de module")).not.toBeInTheDocument();
  });
});

describe("SectieFoutgrens", () => {
  const Kapot = () => {
    throw new Error("kapot");
  };

  it("toont een zichtbare melding in plaats van de sectie en laat de rest staan", () => {
    render(
      <IntlProvider locale="nl" messages={messages} onError={() => {}}>
        <p>rest van de pagina</p>
        <SectieFoutgrens>
          <Kapot />
        </SectieFoutgrens>
      </IntlProvider>,
    );

    expect(screen.getByRole("alert")).toHaveTextContent(
      "Dit onderdeel kan niet worden getoond.",
    );
    expect(screen.getByText("rest van de pagina")).toBeVisible();
  });
});
