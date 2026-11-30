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

  const render = async (
    status: Promise<SessieStatus>,
    navigeer = vi.fn(),
    kinderen: React.ReactNode = "kind",
  ) => {
    await act(async () => {
      root.render(
        <IntlProvider locale="nl" messages={{}} onError={() => {}}>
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

  it("stuurt een anonieme gebruiker met een enkel inlogmiddel meteen naar de backend, met het huidige pad", async () => {
    const navigeer = await render(Promise.resolve(anoniem(["digid"])));

    expect(navigeer).toHaveBeenCalledWith(
      "/oauth2/authorization/00000099000000000001?inlogmiddel=digid&returnTo=%2Fzaken",
    );
    expect(container.textContent).toBe("");
  });

  it("toont een knop per inlogmiddel als er meer zijn", async () => {
    const navigeer = await render(
      Promise.resolve(anoniem(["digid", "gebruikersnaam"])),
    );

    const knoppen = Array.from(container.querySelectorAll("button"));
    expect(knoppen.map((k) => k.textContent)).toEqual([
      "digid",
      "gebruikersnaam",
    ]);
    expect(navigeer).not.toHaveBeenCalled();

    act(() => knoppen[1].click());

    expect(navigeer).toHaveBeenCalledWith(
      "/oauth2/authorization/00000099000000000001?inlogmiddel=gebruikersnaam&returnTo=%2Fzaken",
    );
  });

  it("toont elk inlogmiddel in een eigen kaart met een kop en een knop", async () => {
    await render(Promise.resolve(anoniem(["digid", "gebruikersnaam"])));

    const kaarten = Array.from(container.querySelectorAll("section"));
    expect(
      kaarten.map((k) => [
        k.querySelector("h2")?.textContent,
        k.querySelectorAll("button").length,
      ]),
    ).toEqual([
      ["digid", 1],
      ["gebruikersnaam", 1],
    ]);
  });

  it("geeft elke kaart de kop als toegankelijke naam", async () => {
    await render(Promise.resolve(anoniem(["digid", "gebruikersnaam"])));

    const kaarten = Array.from(container.querySelectorAll("section"));
    expect(kaarten).toHaveLength(2);
    for (const kaart of kaarten) {
      const kopId = kaart.getAttribute("aria-labelledby");
      expect(kopId).toBeTruthy();
      expect(container.querySelector(`#${CSS.escape(kopId!)}`)?.tagName).toBe(
        "H2",
      );
    }
  });

  it("stuurt een keuze voor yivi met het inlogmiddel yivi naar de backend (de broker kiest de backend)", async () => {
    const navigeer = await render(
      Promise.resolve(anoniem(["gebruikersnaam", "yivi"])),
    );

    const knop = Array.from(container.querySelectorAll("button")).find(
      (k) => k.textContent === "yivi",
    );
    act(() => knop!.click());

    expect(navigeer).toHaveBeenCalledWith(
      "/oauth2/authorization/00000099000000000001?inlogmiddel=yivi&returnTo=%2Fzaken",
    );
  });

  it("toont na een mislukte login een melding in plaats van opnieuw door te sturen", async () => {
    window.history.replaceState({}, "", "/?inloggen=mislukt");

    const navigeer = await render(Promise.resolve(anoniem(["digid"])));

    expect(navigeer).not.toHaveBeenCalled();
    expect(container.querySelector("[role=alert]")).not.toBeNull();
    expect(container.querySelectorAll("button")).toHaveLength(1);
  });

  it("toont een melding als de sessie niet op te halen is", async () => {
    await render(Promise.reject(new Error("netwerk")));

    expect(container.querySelector("[role=alert]")).not.toBeNull();
  });

  it("toont een melding en een weg terug naar inloggen zodra de backend 401 geeft", async () => {
    let verlopen: () => void = () => {};
    const Verloop = () => {
      verlopen = useContext(SessionContext).markeerVerlopen;
      return <span>pagina</span>;
    };
    await render(
      Promise.resolve({
        ...ingelogd,
        loginPad: "/oauth2/authorization/1",
        inlogmiddelen: ["digid"],
      }),
      vi.fn(),
      <Verloop />,
    );
    expect(container.textContent).toBe("pagina");

    act(() => verlopen());

    expect(container.querySelector("[role=alert]")).not.toBeNull();
    expect(container.textContent).not.toContain("pagina");
    expect(container.querySelectorAll("button")).toHaveLength(1);
  });
});
