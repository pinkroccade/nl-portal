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
import { describe, expect, it, vi } from "vitest";
import { ReactElement, useState } from "react";
import {
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from "@testing-library/react";
import { IntlProvider } from "react-intl";
import {
  DEFAULT_LOCALES,
  EN_GB_MESSAGES,
  NL_NL_MESSAGES,
} from "@nl-portal/nl-portal-localization";
import ModuleList from "../../components/ModuleList";
import type { Onvolledig } from "../../utils/onvolledig";
import { itIsAccessible } from "../axe";

const ZAKEN_BERICHTEN = {
  titel: "zaken.onvolledig.title",
  tekstEen: "zaken.onvolledig.text.een",
  tekstMeer: "zaken.onvolledig.text.meer",
  tekstAfgekapt: "onvolledig.text.afgekapt",
  opnieuw: "zaken.opnieuw",
  referentienummer: "zaken.fout.referentienummer",
};

const eenBron: Onvolledig = {
  ontbrekendeBronnen: [
    {
      bronlabel: "Vergunningsysteem",
      correlatieId: "abc-1",
      reden: "NIET_BEREIKBAAR",
    },
  ],
  afgekapt: false,
};

const metIntl = (ui: ReactElement, taal: "nl" | "en" = "nl") => (
  <IntlProvider
    locale={taal}
    messages={
      taal === "nl"
        ? NL_NL_MESSAGES[DEFAULT_LOCALES.DUTCH]
        : EN_GB_MESSAGES[DEFAULT_LOCALES.ENGLISH]
    }
    onError={() => {}}
  >
    {ui}
  </IntlProvider>
);

const lijst = (
  props: Partial<Parameters<typeof ModuleList<string>>[0]> = {},
  taal: "nl" | "en" = "nl",
) =>
  metIntl(
    <ModuleList<string>
      loading={false}
      items={["Zaak A", "Zaak B"]}
      renderItem={(item) => <p key={item}>{item}</p>}
      emptyMessage="Er zijn geen zaken."
      title="Mijn zaken"
      onvolledigBerichten={ZAKEN_BERICHTEN}
      {...props}
    />,
    taal,
  );

// Een echte klik zet eerst de focus op de knop; fireEvent doet dat niet.
const klik = (knop: HTMLElement) => {
  knop.focus();
  fireEvent.click(knop);
};

describe("ModuleList: onvolledig", () => {
  it("toont de bestaande lijst met een statusmelding erboven", () => {
    render(lijst({ onvolledig: eenBron }));

    const melding = screen.getByRole("status");
    expect(melding).toHaveTextContent("Uw overzicht is mogelijk niet volledig");
    expect(melding).toHaveTextContent(
      "We konden de zaken uit het Vergunningsysteem nu niet ophalen.",
    );
    expect(screen.getByText("Zaak A")).toBeVisible();
    expect(screen.getByText("Zaak B")).toBeVisible();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
    // De melding staat boven de lijst.
    expect(
      melding.compareDocumentPosition(screen.getByText("Zaak A")) &
        Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
  });

  it("toont bij een lege lijst met onvolledig de melding en nooit de lege staat", () => {
    render(lijst({ items: [], onvolledig: eenBron }));

    expect(screen.getByRole("status")).toHaveTextContent(
      "mogelijk niet volledig",
    );
    expect(screen.queryByText("Er zijn geen zaken.")).not.toBeInTheDocument();
  });

  it("toont de lege staat ook niet als `showEmpty` uit staat en er toch iets ontbreekt", () => {
    render(lijst({ items: undefined, showEmpty: false, onvolledig: eenBron }));

    expect(screen.getByRole("status")).toBeVisible();
    expect(screen.queryByText("Er zijn geen zaken.")).not.toBeInTheDocument();
  });

  it("toont de lege staat wel als er niets ontbreekt", () => {
    render(lijst({ items: [] }));

    expect(screen.getByText("Er zijn geen zaken.")).toBeVisible();
    expect(screen.queryByRole("status")).not.toBeInTheDocument();
  });

  it("toont als alle bronnen weg zijn de bestaande fout in plaats van de lijst en nooit de lege staat", () => {
    render(
      lijst({
        items: undefined,
        fout: { uitkomst: "koppelingsfout", correlatieId: "abc-2" },
      }),
    );

    expect(screen.getByRole("alert")).toHaveTextContent(
      "Het bronsysteem is tijdelijk niet bereikbaar",
    );
    expect(screen.getByRole("alert")).toHaveTextContent("abc-2");
    expect(screen.queryByRole("status")).not.toBeInTheDocument();
    expect(screen.queryByText("Er zijn geen zaken.")).not.toBeInTheDocument();
  });

  it("toont tijdens het laden het skelet en nog geen melding of lege staat", () => {
    const { container } = render(
      lijst({ loading: true, items: undefined, onvolledig: eenBron }),
    );

    expect(container.querySelector("[data-onvolledig]")).toBeNull();
    expect(screen.queryByText("Er zijn geen zaken.")).not.toBeInTheDocument();
  });

  it("noemt meer ontbrekende bronnen in één melding, met elk referentienummer en zonder de reden", () => {
    render(
      lijst({
        onvolledig: {
          ontbrekendeBronnen: [
            ...eenBron.ontbrekendeBronnen,
            { bronlabel: "Bouwdossiers", correlatieId: "abc-3" },
          ],
          afgekapt: false,
        },
      }),
    );

    const melding = screen.getByRole("status");
    expect(screen.getAllByRole("status")).toHaveLength(1);
    expect(melding).toHaveTextContent(
      "We konden de zaken uit Vergunningsysteem en Bouwdossiers nu niet ophalen.",
    );
    expect(melding).toHaveTextContent("Referentienummer: abc-1");
    expect(melding).toHaveTextContent("Referentienummer: abc-3");
    expect(melding).not.toHaveTextContent("NIET_BEREIKBAAR");
  });

  it("toont een afgekapte lijst zonder ontbrekende bron met de algemene afgekapt-tekst", () => {
    render(lijst({ onvolledig: { ontbrekendeBronnen: [], afgekapt: true } }));

    expect(screen.getByRole("status")).toHaveTextContent(
      "het is niet de volledige lijst",
    );
  });

  it("toont bij een ontbrekende bron én een afgekapte lijst allebei de teksten in één melding", () => {
    render(lijst({ onvolledig: { ...eenBron, afgekapt: true } }));

    expect(screen.getAllByRole("status")).toHaveLength(1);
    const melding = screen.getByRole("status");
    expect(melding).toHaveTextContent(
      "We konden de zaken uit het Vergunningsysteem",
    );
    expect(melding).toHaveTextContent("niet de volledige lijst");
  });

  it("gebruikt zonder eigen berichten de algemene teksten, ook in het Engels", () => {
    render(
      lijst({ onvolledigBerichten: undefined, onvolledig: eenBron }, "en"),
    );

    expect(screen.getByRole("status")).toHaveTextContent(
      "Your overview may be incomplete",
    );
    expect(screen.getByRole("status")).toHaveTextContent(
      "We could not retrieve the data from Vergunningsysteem right now.",
    );
  });

  it("heeft zonder `onOpnieuw` geen knop en met `onOpnieuw` een knop die opnieuw ophaalt", async () => {
    const onOpnieuw = vi.fn().mockResolvedValue(false);
    const { rerender } = render(lijst({ onvolledig: eenBron }));
    expect(screen.queryByRole("button")).not.toBeInTheDocument();

    rerender(lijst({ onvolledig: eenBron, onOpnieuw }));
    klik(screen.getByRole("button", { name: "Opnieuw proberen" }));

    await waitFor(() => expect(onOpnieuw).toHaveBeenCalledOnce());
    // Mislukt het opnieuw, dan blijven melding en knop staan en houdt de knop de focus.
    expect(
      screen.getByRole("button", { name: "Opnieuw proberen" }),
    ).toHaveFocus();
  });

  it("zet de focus op de lijst als het opnieuw proberen lukt en de knop verdwijnt", async () => {
    const Pagina = () => {
      const [onvolledig, setOnvolledig] = useState<Onvolledig | undefined>(
        eenBron,
      );
      return lijst({
        onvolledig,
        onOpnieuw: async () => {
          setOnvolledig(undefined);
          return true;
        },
      });
    };
    render(<Pagina />);

    klik(screen.getByRole("button", { name: "Opnieuw proberen" }));

    await waitFor(() => expect(screen.queryByRole("status")).toBeNull());
    expect(within(document.body).getByText("Zaak A")).toBeVisible();
    await waitFor(() =>
      expect(screen.getByText("Mijn zaken").closest("section")).toHaveFocus(),
    );
  });

  it("verplaatst de focus niet als de melding verschijnt", () => {
    const knop = document.createElement("button");
    document.body.append(knop);
    knop.focus();

    render(lijst({ onvolledig: eenBron }));

    expect(knop).toHaveFocus();
    knop.remove();
  });

  itIsAccessible(() => lijst({ onvolledig: eenBron, onOpnieuw: () => {} }));
  itIsAccessible(() =>
    lijst({ items: [], onvolledig: eenBron, onOpnieuw: () => {} }),
  );
});
