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
import { describe, it, expect, vi, afterEach, beforeEach } from "vitest";
import { act } from "react";
import { createRoot, Root } from "react-dom/client";
import { IntlProvider } from "react-intl";
import ProtectedApp from "../../components/ProtectedApp";
import SessionContext from "../../session/SessionContext";

// jsdom doesn't implement the <dialog> element's imperative API used by @gemeente-denhaag/modal.
(
  globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }
).IS_REACT_ACT_ENVIRONMENT = true;
HTMLDialogElement.prototype.showModal = function () {
  this.setAttribute("open", "");
};
HTMLDialogElement.prototype.close = function () {
  this.removeAttribute("open");
};

const logoutMock = vi.fn();

describe("ProtectedApp", () => {
  let container: HTMLDivElement;
  let root: Root;

  beforeEach(() => {
    logoutMock.mockClear();
    container = document.createElement("div");
    document.body.appendChild(container);
    root = createRoot(container);
  });

  afterEach(() => {
    act(() => root.unmount());
    container.remove();
  });

  const render = (idleTimeoutMinutes: number, autoIdleSessionLogout = true) =>
    act(() => {
      root.render(
        <IntlProvider locale="en" messages={{}} onError={() => {}}>
          <SessionContext.Provider
            value={{
              sessie: { ingelogd: true },
              isCompany: false,
              isProxy: false,
              markeerVerlopen: () => {},
              logout: logoutMock,
            }}
          >
            <ProtectedApp
              idleTimeoutMinutes={idleTimeoutMinutes}
              autoIdleSessionLogout={autoIdleSessionLogout}
            >
              child
            </ProtectedApp>
          </SessionContext.Provider>
        </IntlProvider>,
      );
    });

  it("logs out through the session when the idle logout warning is confirmed", () => {
    vi.useFakeTimers();

    try {
      render(5);

      // the "show warning" IdleTimer fires after (idleTimeoutMinutes - 5) minutes, i.e. immediately.
      act(() => {
        vi.advanceTimersByTime(1);
      });

      const logoutButton = Array.from(
        container.querySelectorAll("button"),
      ).find((button) => button.textContent === "auth.inactive.logout");
      expect(logoutButton).toBeDefined();

      act(() => {
        logoutButton?.click();
      });

      expect(logoutMock).toHaveBeenCalled();
    } finally {
      vi.useRealTimers();
    }
  });

  it("logs out automatically after the idle timeout", () => {
    vi.useFakeTimers();

    try {
      render(15);

      act(() => {
        vi.advanceTimersByTime(15 * 60 * 1000);
      });

      expect(logoutMock).toHaveBeenCalled();
    } finally {
      vi.useRealTimers();
    }
  });

  it("does not run a timer when idle logout is switched off", () => {
    vi.useFakeTimers();

    try {
      render(1, false);

      act(() => {
        vi.advanceTimersByTime(60 * 60 * 1000);
      });

      expect(logoutMock).not.toHaveBeenCalled();
      expect(container.textContent).toBe("child");
    } finally {
      vi.useRealTimers();
    }
  });

  describe("activiteit melden aan de backend", () => {
    const fetchMock = vi.fn();

    beforeEach(() => {
      fetchMock
        .mockReset()
        .mockResolvedValue(new Response(null, { status: 204 }));
      vi.stubGlobal("fetch", fetchMock);
      vi.useFakeTimers();
    });

    afterEach(() => {
      vi.useRealTimers();
      vi.unstubAllGlobals();
    });

    const aantalMeldingen = () =>
      fetchMock.mock.calls.filter(
        ([url, init]) =>
          url === "/api/sessie/activiteit" && init?.method === "POST",
      ).length;
    const beweeg = () =>
      act(() => void window.dispatchEvent(new Event("keydown")));

    it("meldt activiteit hoogstens eens per minuut", () => {
      render(15);

      beweeg();
      expect(aantalMeldingen()).toBe(0);

      act(() => void vi.advanceTimersByTime(60 * 1000));
      beweeg();
      beweeg();
      expect(aantalMeldingen()).toBe(1);

      act(() => void vi.advanceTimersByTime(59 * 1000));
      beweeg();
      expect(aantalMeldingen()).toBe(1);

      act(() => void vi.advanceTimersByTime(1000));
      beweeg();
      expect(aantalMeldingen()).toBe(2);
    });

    it("meldt activiteit direct bij Ingelogd blijven", () => {
      render(5);
      act(() => void vi.advanceTimersByTime(1));

      const knop = Array.from(container.querySelectorAll("button")).find(
        (button) => button.textContent === "auth.inactive.stayLoggedIn",
      );
      act(() => knop?.click());

      expect(aantalMeldingen()).toBe(1);
    });

    it("meldt niets als automatisch uitloggen uit staat", () => {
      render(15, false);

      act(() => void vi.advanceTimersByTime(5 * 60 * 1000));
      beweeg();

      expect(aantalMeldingen()).toBe(0);
    });

    it("toont geen fout en blijft werken als het melden mislukt", () => {
      fetchMock.mockRejectedValue(new Error("offline"));
      render(15);

      act(() => void vi.advanceTimersByTime(60 * 1000));
      beweeg();

      expect(aantalMeldingen()).toBe(1);
      expect(container.textContent).toBe("child");
    });
  });
});
