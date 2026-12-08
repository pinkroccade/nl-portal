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
import { act, useContext } from "react";
import { createRoot, Root } from "react-dom/client";
import { IntlProvider } from "react-intl";
import axe from "axe-core";
import SessionContext, { SessionProvider } from "../../session/SessionContext";
import type { SessieStatus } from "../../session/sessie";

(
  globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }
).IS_REACT_ACT_ENVIRONMENT = true;
HTMLDialogElement.prototype.showModal = function () {
  this.setAttribute("open", "");
};
HTMLDialogElement.prototype.close = function () {
  this.removeAttribute("open");
};

const ingelogd: SessieStatus = {
  ingelogd: true,
  vertegenwoordigde: "bedrijf",
  namensEenAnder: true,
  inlogmiddel: "digid",
  inactiviteitSeconden: 900,
};
const LOGIN = "/oauth2/authorization/00000099000000000001";
const MELDINGEN: Record<string, string> = {
  "auth.login.title": "Inloggen",
  "auth.login.mislukt": "Inloggen is niet gelukt.",
  "auth.login.geannuleerd": "U heeft het inloggen geannuleerd.",
  "auth.login.verlopen": "Uw sessie is verlopen.",
  "auth.login.fout": "Sessie niet op te halen.",
  "auth.login.kaart.digid": "Inloggen met DigiD",
  "auth.login.kaart.yivi": "Inloggen met Yivi",
  "auth.login.gebruikersnaam": "Inloggen met gebruikersnaam",
  "auth.login.ondertitel.digid": "Laat zien wie u bent",
  "auth.login.ondertitel.yivi": "Met de Yivi-app",
  "auth.login.knop": "Inloggen",
  "auth.login.gemachtigd.vraag": "Bent u gemachtigd?",
  "auth.login.digid.gemachtigde": "Log in plaats hiervan in als gemachtigde.",
  "auth.login.digid.geen": "Geen DigiD?",
  "auth.login.digid.aanvragen": "Vraag DigiD aan",
};
const anoniem = (inlogmiddelen: string[]): SessieStatus => ({
  ingelogd: false,
  loginPad: "/oauth2/authorization/00000099000000000001",
  inlogmiddelen,
});

describe("SessionProvider", () => {
  let container: HTMLDivElement;
  let root: Root;

  beforeEach(() => {
    container = document.createElement("div");
    document.body.appendChild(container);
    root = createRoot(container);
    window.history.replaceState({}, "", "/zaken");
  });

  afterEach(() => {
    act(() => root.unmount());
    container.remove();
    vi.restoreAllMocks();
  });

  const knop = (naam: string) =>
    Array.from(container.querySelectorAll("button")).find(
      (k) => k.textContent === naam,
    )!;

  /** De inlogknop in de kaart met deze kop. */
  const kaartKnop = (kop: string) =>
    Array.from(container.querySelectorAll("section"))
      .find((k) => k.querySelector("h2")?.textContent === kop)
      ?.querySelector("button");

  const linkNaam = (naam: string) =>
    Array.from(container.querySelectorAll("main a")).find(
      (l) => l.textContent === naam,
    ) as HTMLAnchorElement | undefined;

  const render = async (
    status: Promise<SessieStatus>,
    navigeer = vi.fn(),
    kinderen: React.ReactNode = "kind",
    extra: Record<string, string> = {},
  ) => {
    await act(async () => {
      root.render(
        <IntlProvider
          locale="nl"
          messages={{ ...MELDINGEN, ...extra }}
          onError={() => {}}
        >
          <SessionProvider
            haalStatus={() => status}
            navigeer={navigeer}
            autoIdleSessionLogout={false}
          >
            {kinderen}
          </SessionProvider>
        </IntlProvider>,
      );
      await status.catch(() => {});
    });
    return navigeer;
  };

  it("toont niets zolang de sessie wordt opgehaald", () => {
    act(() => {
      root.render(
        <IntlProvider locale="nl" messages={{}} onError={() => {}}>
          <SessionProvider haalStatus={() => new Promise(() => {})}>
            kind
          </SessionProvider>
        </IntlProvider>,
      );
    });

    expect(container.textContent).toBe("");
  });

  it("toont de kinderen voor een ingelogde burger en geeft type vertegenwoordigde en namens-een-ander door", async () => {
    const Lezer = () => {
      const { isCompany, isProxy, sessie } = useContext(SessionContext);
      return <span>{`${isCompany}-${isProxy}-${sessie.inlogmiddel}`}</span>;
    };

    await render(Promise.resolve(ingelogd), vi.fn(), <Lezer />);

    expect(container.textContent).toBe("true-true-digid");
  });

  it("leidt een anonieme gebruiker naar /inloggen met de deeplink als terugkeerdoel, ook bij een enkel middel", async () => {
    const navigeer = await render(Promise.resolve(anoniem(["digid"])));

    expect(window.location.pathname).toBe("/inloggen");
    expect(window.location.search).toBe("?returnTo=%2Fzaken");
    expect(navigeer).not.toHaveBeenCalled();
    expect(container.querySelector("h1")?.textContent).toBe("Inloggen");
  });

  it("neemt van de beginpagina geen terugkeerdoel mee", async () => {
    window.history.replaceState({}, "", "/");

    await render(Promise.resolve(anoniem(["digid"])));

    expect(window.location.pathname + window.location.search).toBe("/inloggen");
  });

  it("toont een bestaande sessie geen inlogpagina en brengt /inloggen terug naar het terugkeerdoel", async () => {
    window.history.replaceState({}, "", "/inloggen?returnTo=%2Fzaken%2F1");

    await render(Promise.resolve(ingelogd));

    expect(container.textContent).toBe("kind");
    expect(window.location.pathname).toBe("/zaken/1");
  });

  it("brengt een bestaande sessie op /inloggen zonder terugkeerdoel naar de beginpagina", async () => {
    window.history.replaceState({}, "", "/inloggen");

    await render(Promise.resolve(ingelogd));

    expect(window.location.pathname).toBe("/");
  });

  it("keert na inloggen terug naar de oorspronkelijke deeplink", async () => {
    const navigeer = await render(
      Promise.resolve(anoniem(["digid", "gebruikersnaam"])),
    );

    act(() => linkNaam("Inloggen met gebruikersnaam")!.click());

    expect(navigeer).toHaveBeenCalledWith(
      `${LOGIN}?inlogmiddel=gebruikersnaam&returnTo=%2Fzaken`,
    );
  });

  it.each([
    "//evil.example/pad",
    "https://evil.example/",
    "/\\evil.example",
    "javascript:alert(1)",
    "/pad<script>",
  ])("negeert het onveilige terugkeerdoel %s", async (doel) => {
    window.history.replaceState(
      {},
      "",
      `/inloggen?returnTo=${encodeURIComponent(doel)}`,
    );
    const navigeer = await render(Promise.resolve(anoniem(["digid"])));

    act(() => knop("Inloggen").click());

    expect(navigeer).toHaveBeenCalledWith(`${LOGIN}?inlogmiddel=digid`);
  });

  it("keert niet terug naar /inloggen zelf", async () => {
    window.history.replaceState({}, "", "/inloggen?returnTo=%2Finloggen");
    const navigeer = await render(Promise.resolve(anoniem(["digid"])));

    act(() => knop("Inloggen").click());

    expect(navigeer).toHaveBeenCalledWith(`${LOGIN}?inlogmiddel=digid`);
  });

  it("toont de organisatienaam op de pagina", async () => {
    await render(Promise.resolve(anoniem(["digid"])), vi.fn(), "kind", {
      "auth.login.organisatie": "Gemeente Voorbeeld",
    });

    expect(container.querySelector("main")?.textContent).toContain(
      "Gemeente Voorbeeld",
    );
  });

  it("toont zonder ingestelde organisatienaam geen berichtsleutel", async () => {
    await render(Promise.resolve(anoniem(["digid"])));

    expect(container.querySelector("main")?.textContent).not.toContain(
      "auth.login.organisatie",
    );
  });

  it("toont de introductietekst alleen als die is ingesteld", async () => {
    await render(Promise.resolve(anoniem(["digid"])), vi.fn(), "kind", {
      "auth.login.intro": "Regel uw zaken online.",
    });

    expect(container.querySelector("main")?.textContent).toContain(
      "Regel uw zaken online.",
    );
  });

  it("zet de kop vóór en de voet na de inlogpagina", async () => {
    const status = Promise.resolve(anoniem(["digid"]));
    await act(async () => {
      root.render(
        <IntlProvider locale="nl" messages={MELDINGEN} onError={() => {}}>
          <SessionProvider
            haalStatus={() => status}
            autoIdleSessionLogout={false}
            loginKop={<header data-testid="kop" />}
            loginVoet={<footer data-testid="voet" />}
          >
            kind
          </SessionProvider>
        </IntlProvider>,
      );
      await status;
    });

    const kader = container.firstElementChild!;
    expect(kader.firstElementChild?.getAttribute("data-testid")).toBe("kop");
    expect(kader.lastElementChild?.getAttribute("data-testid")).toBe("voet");
    expect(kader.querySelector("main")).not.toBeNull();
  });

  it("toont een annuleringsmelding bij error=access_denied", async () => {
    window.history.replaceState({}, "", "/?error=access_denied");

    await render(Promise.resolve(anoniem(["digid"])));

    expect(container.querySelector("[role=alert]")?.textContent).toBe(
      MELDINGEN["auth.login.geannuleerd"],
    );
  });

  it("toont bij een andere fout de vaste foutmelding en niet de foutcode uit de URL", async () => {
    window.history.replaceState({}, "", "/?error=server_error%3Cb%3E");

    await render(Promise.resolve(anoniem(["digid"])));

    const tekst = container.querySelector("[role=alert]")?.textContent;
    expect(tekst).toBe(MELDINGEN["auth.login.mislukt"]);
    expect(tekst).not.toContain("server_error");
  });

  it("toont na een mislukte login een melding", async () => {
    window.history.replaceState({}, "", "/?inloggen=mislukt");

    const navigeer = await render(Promise.resolve(anoniem(["digid"])));

    expect(navigeer).not.toHaveBeenCalled();
    expect(container.querySelector("[role=alert]")?.textContent).toBe(
      MELDINGEN["auth.login.mislukt"],
    );
    expect(window.location.pathname).toBe("/inloggen");
  });

  it("toont de DigiD-kaart volgens het Den Haag-sjabloon: logo, kop, ondertitel, knop en voettekst", async () => {
    await render(Promise.resolve(anoniem(["digid", "gebruikersnaam"])));

    const kaart = container.querySelector("section")!;
    expect(kaart.querySelector("h2")?.textContent).toBe("Inloggen met DigiD");
    expect(kaart.querySelector("header img")).not.toBeNull();
    expect(kaart.querySelector("header p")?.textContent).toBe(
      "Laat zien wie u bent",
    );
    expect(
      Array.from(kaart.querySelectorAll("button")).map((k) => k.textContent),
    ).toEqual(["Inloggen"]);
    expect(kaart.querySelector("footer")?.textContent).toBe(
      "Geen DigiD? Vraag DigiD aan",
    );
    const link = kaart.querySelector("footer a")!;
    expect(link.getAttribute("href")).toBe("https://digid.nl");
    expect(link.getAttribute("target")).toBeNull();
  });

  it("toont de kop Inloggen en daaronder de link voor gemachtigden alleen als digid-machtigen actief is, en stuurt die alias", async () => {
    const navigeer = await render(
      Promise.resolve(anoniem(["digid", "digid-machtigen"])),
    );

    expect(container.querySelectorAll("section")).toHaveLength(1);
    expect(container.querySelector("h1")?.textContent).toBe("Inloggen");
    expect(
      Array.from(container.querySelectorAll("button")).map(
        (k) => k.textContent,
      ),
    ).toEqual(["Inloggen"]);
    const link = Array.from(container.querySelectorAll("main > header a"));
    expect(link.map((l) => l.textContent)).toEqual([
      "Log in plaats hiervan in als gemachtigde.",
    ]);
    expect(link[0].getAttribute("aria-label")).toBeNull();

    act(() => (link[0] as HTMLAnchorElement).click());

    expect(navigeer).toHaveBeenCalledWith(
      `${LOGIN}?inlogmiddel=digid-machtigen&returnTo=%2Fzaken`,
    );
  });

  it("toont de link voor gemachtigden niet zonder digid-machtigen", async () => {
    await render(Promise.resolve(anoniem(["digid"])));

    expect(container.textContent).not.toContain("gemachtigd");
    expect(container.querySelectorAll("main > header a")).toHaveLength(0);
  });

  it("zet een inactief middel niet in de DOM", async () => {
    await render(Promise.resolve(anoniem(["gebruikersnaam"])));

    expect(container.textContent).not.toContain("DigiD");
    expect(container.querySelectorAll("main a")).toHaveLength(1);
    expect(container.querySelectorAll("section")).toHaveLength(0);
  });

  it("opent niets in een pop-up of nieuw tabblad", async () => {
    await render(Promise.resolve(anoniem(["digid", "yivi"])));

    expect(container.querySelectorAll("[target]")).toHaveLength(0);
  });

  it("geeft knoppen een toegankelijke naam die gelijk is aan de zichtbare naam", async () => {
    await render(Promise.resolve(anoniem(["digid", "gebruikersnaam"])));

    for (const k of Array.from(container.querySelectorAll("button"))) {
      expect(k.getAttribute("aria-label")).toBeNull();
    }
  });

  it("heeft geen AA-bevindingen volgens axe", async () => {
    window.history.replaceState({}, "", "/?error=access_denied");
    await render(
      Promise.resolve(
        anoniem(["digid", "digid-machtigen", "yivi", "gebruikersnaam"]),
      ),
    );

    const resultaat = await axe.run(container, {
      runOnly: ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "wcag22aa"],
      // jsdom rekent geen kleuren uit: contrast wordt in de browser getoetst.
      rules: { "color-contrast": { enabled: false } },
    });

    expect(resultaat.violations.map((v) => v.id)).toEqual([]);
  });

  it("toont elk ander inlogmiddel in een eigen kaart met een kop en een knop", async () => {
    await render(Promise.resolve(anoniem(["yivi", "gebruikersnaam"])));

    const kaarten = Array.from(container.querySelectorAll("section"));
    expect(
      kaarten.map((k) => [
        k.querySelector("h2")?.textContent,
        k.querySelectorAll("button").length,
      ]),
    ).toEqual([["Inloggen met Yivi", 1]]);
    for (const kaart of kaarten) {
      const kopId = kaart.getAttribute("aria-labelledby");
      expect(container.querySelector(`#${CSS.escape(kopId!)}`)?.tagName).toBe(
        "H2",
      );
    }
  });

  it("toont gebruikersnaam als platte link onder de kaarten, niet als kaart, en alleen met het middel", async () => {
    await render(Promise.resolve(anoniem(["digid", "gebruikersnaam"])));

    expect(container.querySelectorAll("section")).toHaveLength(1);
    const link = linkNaam("Inloggen met gebruikersnaam")!;
    expect(link.getAttribute("aria-label")).toBeNull();
    expect(link.getAttribute("target")).toBeNull();
    expect(
      container.querySelector("section")!.compareDocumentPosition(link) &
        Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();

    act(() => root.unmount());
    root = createRoot(container);
    await render(Promise.resolve(anoniem(["digid"])));

    expect(container.textContent).not.toContain("gebruikersnaam");
  });

  it("start gebruikersnaam niet via een query-parameter van de inlogpagina", async () => {
    window.history.replaceState({}, "", "/inloggen?inlogmiddel=gebruikersnaam");
    const navigeer = await render(Promise.resolve(anoniem(["digid"])));

    expect(navigeer).not.toHaveBeenCalled();
    expect(container.textContent).not.toContain("gebruikersnaam");
  });

  it("stuurt een keuze voor yivi met het inlogmiddel yivi naar de backend", async () => {
    const navigeer = await render(
      Promise.resolve(anoniem(["gebruikersnaam", "yivi"])),
    );

    act(() => kaartKnop("Inloggen met Yivi")!.click());

    expect(navigeer).toHaveBeenCalledWith(
      `${LOGIN}?inlogmiddel=yivi&returnTo=%2Fzaken`,
    );
  });

  it("toont een melding als de sessie niet op te halen is", async () => {
    await render(Promise.reject(new Error("netwerk")));

    expect(container.querySelector("[role=alert]")).not.toBeNull();
  });

  describe("verlopen sessie", () => {
    let verlopen: () => void = () => {};
    const Verloop = () => {
      verlopen = useContext(SessionContext).markeerVerlopen;
      return <span>pagina</span>;
    };

    /** Rendert met een haalStatus die de antwoorden achter elkaar geeft; het eerste is de status bij het laden. */
    const renderMetAntwoorden = async (
      navigeer: (url: string) => void,
      ...antwoorden: Array<SessieStatus | Error>
    ) => {
      const haalStatus = vi.fn();
      antwoorden.forEach((a) =>
        haalStatus.mockImplementationOnce(() =>
          a instanceof Error ? Promise.reject(a) : Promise.resolve(a),
        ),
      );
      await act(async () => {
        root.render(
          <IntlProvider locale="nl" messages={MELDINGEN} onError={() => {}}>
            <SessionProvider
              haalStatus={haalStatus}
              navigeer={navigeer}
              autoIdleSessionLogout={false}
            >
              <Verloop />
            </SessionProvider>
          </IntlProvider>,
        );
      });
      return haalStatus;
    };

    const markeer = async () => {
      await act(async () => verlopen());
    };

    it("toont na een 401 de verlopen-melding en de inlogkaarten uit de nieuwe, anonieme status", async () => {
      await renderMetAntwoorden(vi.fn(), ingelogd, anoniem(["digid", "yivi"]));
      expect(container.textContent).toBe("pagina");

      await markeer();

      expect(container.textContent).not.toContain("pagina");
      expect(container.textContent).toContain("Uw sessie is verlopen.");
      expect(kaartKnop("Inloggen met DigiD")).toBeDefined();
      expect(kaartKnop("Inloggen met Yivi")).toBeDefined();
    });

    it("keert na opnieuw inloggen terug naar de pagina waar de burger was toen de sessie verliep", async () => {
      const navigeer = vi.fn();
      await renderMetAntwoorden(navigeer, ingelogd, anoniem(["digid", "yivi"]));
      window.history.pushState({}, "", "/zaken/123?tab=2");

      await markeer();
      act(() => kaartKnop("Inloggen met Yivi")!.click());

      expect(navigeer).toHaveBeenCalledWith(
        `${LOGIN}?inlogmiddel=yivi&returnTo=%2Fzaken%2F123%3Ftab%3D2`,
      );
    });

    it("laat de app staan als de sessie nog ingelogd blijkt (een losse 401)", async () => {
      await renderMetAntwoorden(vi.fn(), ingelogd, ingelogd);

      await markeer();

      expect(container.textContent).toBe("pagina");
    });

    it("waarschuwt in de console als een 401 komt terwijl de sessie nog geldig is", async () => {
      const waarschuwing = vi
        .spyOn(console, "warn")
        .mockImplementation(() => {});
      await renderMetAntwoorden(vi.fn(), ingelogd, ingelogd);

      await markeer();

      expect(waarschuwing).toHaveBeenCalledTimes(1);
    });

    it("toont de foutmelding als de sessiestatus niet op te halen is", async () => {
      await renderMetAntwoorden(vi.fn(), ingelogd, new Error("netwerk"));

      await markeer();

      expect(container.querySelector("[role=alert]")).not.toBeNull();
      expect(container.textContent).toContain("Sessie niet op te halen.");
    });

    it("haalt de status maar één keer op bij meerdere 401's kort na elkaar", async () => {
      const haalStatus = await renderMetAntwoorden(
        vi.fn(),
        ingelogd,
        anoniem(["digid"]),
      );

      await act(async () => {
        verlopen();
        verlopen();
      });

      // 1 laden + 1 controle
      expect(haalStatus).toHaveBeenCalledTimes(2);
    });
  });
});
