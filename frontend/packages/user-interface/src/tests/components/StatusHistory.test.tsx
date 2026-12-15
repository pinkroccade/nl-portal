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
import { describe, it, expect } from "vitest";
import { render, screen, within } from "@testing-library/react";
import { IntlProvider } from "react-intl";
import { StatusType, ZaakStatus } from "@nl-portal/nl-portal-api";
import StatusHistory from "../../components/StatusHistory";

const messages = {
  "element.loading": "Aan het laden",
  "caseDetails.substatussenOnvolledig": "Tussenstappen onvolledig",
};

const renderStatusHistory = (loading: boolean) =>
  render(
    <IntlProvider locale="nl" messages={messages} onError={() => {}}>
      <StatusHistory loading={loading} />
    </IntlProvider>,
  );

const renderMetStatus = (substatussen: unknown) => {
  const status = {
    statustype: { omschrijving: "Behandeling", isEindstatus: false },
    substatussen,
  } as unknown as ZaakStatus;
  return render(
    <IntlProvider locale="nl" messages={messages} onError={() => {}}>
      <StatusHistory
        loading={false}
        statuses={[{ omschrijving: "Behandeling" } as StatusType]}
        status={status}
        statusHistory={[status]}
      />
    </IntlProvider>,
  );
};

describe("StatusHistory", () => {
  it("is truthy", () => {
    expect(StatusHistory).toBeTruthy();
  });

  it("toont tijdens het laden een element met aria-busy en het label van element.loading", () => {
    renderStatusHistory(true);

    const laadindicatoren = screen.getAllByLabelText("Aan het laden");
    expect(laadindicatoren.length).toBeGreaterThan(0);
    for (const laadindicator of laadindicatoren) {
      expect(laadindicator).toHaveAttribute("aria-busy", "true");
      expect(laadindicator).toBeVisible();
    }
  });

  it("geeft ook de plaatsvervanger voor de staptekst zelf het laadlabel", () => {
    const { container } = renderStatusHistory(true);

    const staptTeksten = container.querySelectorAll("p");
    expect(staptTeksten.length).toBeGreaterThan(0);
    for (const stapTekst of staptTeksten) {
      const plaatsvervanger = within(stapTekst).getByLabelText("Aan het laden");
      expect(plaatsvervanger).toHaveAttribute("aria-busy", "true");
    }
  });

  it("meldt aan de gebruiker dat tussenstappen onvolledig zijn als de bron faalde (substatussen null)", () => {
    renderMetStatus(null);

    expect(screen.getByRole("alert")).toHaveTextContent(
      "Tussenstappen onvolledig",
    );
  });

  it("toont geen melding als de substatussen zijn opgehaald, ook als de lijst leeg is", () => {
    renderMetStatus([]);

    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("toont de substappen als de substatussen zijn opgehaald", () => {
    renderMetStatus([
      {
        uuid: "1",
        omschrijving: "Dossier ontvangen",
        tijdstip: "2026-12-01T10:00:00Z",
      },
      {
        uuid: "2",
        omschrijving: "Dossier getoetst",
        tijdstip: "2026-12-02T10:00:00Z",
      },
    ]);

    expect(screen.getByText("Dossier ontvangen")).toBeInTheDocument();
    expect(screen.getByText("Dossier getoetst")).toBeInTheDocument();
    expect(screen.queryByRole("alert")).toBeNull();
  });
});
