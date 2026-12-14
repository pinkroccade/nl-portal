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
import { act, type ReactNode } from "react";
import { createRoot, Root } from "react-dom/client";
import SessionContext, {
  type SessionContextInterface,
} from "../../session/sessieContext";
import useSessieFetch from "../../session/useSessieFetch";

(
  globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }
).IS_REACT_ACT_ENVIRONMENT = true;

describe("useSessieFetch", () => {
  let container: HTMLDivElement;
  let root: Root;
  let fetchMock: ReturnType<typeof vi.fn>;
  let markeerVerlopen: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    container = document.createElement("div");
    document.body.appendChild(container);
    root = createRoot(container);
    fetchMock = vi.fn().mockResolvedValue(new Response("ok", { status: 200 }));
    vi.stubGlobal("fetch", fetchMock);
    markeerVerlopen = vi.fn();
    vi.spyOn(document, "cookie", "get").mockReturnValue(
      "__Host-XSRF-TOKEN=token-1",
    );
  });

  afterEach(() => {
    act(() => root.unmount());
    container.remove();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  const haalFunctie = (
    metProvider = true,
  ): ReturnType<typeof useSessieFetch> => {
    let functie: ReturnType<typeof useSessieFetch> | undefined;
    const Probe = () => {
      functie = useSessieFetch();
      return null;
    };
    const kinderen: ReactNode = <Probe />;
    act(() =>
      root.render(
        metProvider ? (
          <SessionContext.Provider
            value={{ markeerVerlopen } as unknown as SessionContextInterface}
          >
            {kinderen}
          </SessionContext.Provider>
        ) : (
          kinderen
        ),
      ),
    );
    return functie as ReturnType<typeof useSessieFetch>;
  };

  it("stuurt credentials same-origin mee", async () => {
    await haalFunctie()("/api/x");

    expect(fetchMock.mock.calls[0][0]).toBe("/api/x");
    expect(fetchMock.mock.calls[0][1].credentials).toBe("same-origin");
  });

  it("laat een door de aanroeper opgegeven credentials-waarde staan", async () => {
    await haalFunctie()("/api/x", { credentials: "include" });

    expect(fetchMock.mock.calls[0][1].credentials).toBe("include");
  });

  it("voegt de CSRF-header toe bij een POST naar dezelfde origin en behoudt andere headers", async () => {
    await haalFunctie()("/api/x", {
      method: "POST",
      headers: { Accept: "application/json" },
    });

    const init = fetchMock.mock.calls[0][1];
    expect(init.method).toBe("POST");
    expect(new Headers(init.headers).get("X-XSRF-TOKEN")).toBe("token-1");
    expect(new Headers(init.headers).get("Accept")).toBe("application/json");
  });

  it("voegt geen CSRF-header toe bij een GET", async () => {
    await haalFunctie()("/api/x");

    expect(
      new Headers(fetchMock.mock.calls[0][1].headers).has("X-XSRF-TOKEN"),
    ).toBe(false);
  });

  it("meldt de sessie als verlopen bij een 401 en geeft de response terug", async () => {
    fetchMock.mockResolvedValue(new Response("nee", { status: 401 }));

    const response = await haalFunctie()("/api/x");

    expect(markeerVerlopen).toHaveBeenCalledTimes(1);
    expect(response.status).toBe(401);
  });

  it("meldt de sessie ook als verlopen bij een 403 (origin-/CSRF-controle van de BFF)", async () => {
    fetchMock.mockResolvedValue(new Response("nee", { status: 403 }));

    await haalFunctie()("/api/x", { method: "POST" });

    expect(markeerVerlopen).toHaveBeenCalledTimes(1);
  });

  it("meldt de sessie niet als verlopen bij een 403 GEEN_TOEGANG van de eigen backend (#1172)", async () => {
    fetchMock.mockResolvedValue(
      new Response(
        JSON.stringify({
          code: "GEEN_TOEGANG",
          status: 403,
          correlatieId: "c-1",
        }),
        {
          status: 403,
          headers: { "Content-Type": "application/problem+json" },
        },
      ),
    );

    const response = await haalFunctie()("/api/x");

    expect(markeerVerlopen).not.toHaveBeenCalled();
    // De aanroeper kan de body nog lezen.
    expect((await response.json()).code).toBe("GEEN_TOEGANG");
  });

  it("meldt de sessie wel bij een 403 met een andere problem+json-code", async () => {
    fetchMock.mockResolvedValue(
      new Response(JSON.stringify({ code: "ONBEKENDE_FOUT" }), {
        status: 403,
        headers: { "Content-Type": "application/problem+json" },
      }),
    );

    await haalFunctie()("/api/x");

    expect(markeerVerlopen).toHaveBeenCalledTimes(1);
  });

  it("meldt niets bij een 401 van een andere origin", async () => {
    fetchMock.mockResolvedValue(new Response("nee", { status: 401 }));

    await haalFunctie()("https://elders.example/api/x");

    expect(markeerVerlopen).not.toHaveBeenCalled();
  });

  it("meldt niets bij een 200", async () => {
    await haalFunctie()("/api/x");

    expect(markeerVerlopen).not.toHaveBeenCalled();
  });

  it("werkt buiten een SessionProvider als gewone fetch met credentials en CSRF", async () => {
    fetchMock.mockResolvedValue(new Response("nee", { status: 401 }));

    const response = await haalFunctie(false)("/api/x", { method: "POST" });

    expect(response.status).toBe(401);
    const init = fetchMock.mock.calls[0][1];
    expect(init.credentials).toBe("same-origin");
    expect(new Headers(init.headers).get("X-XSRF-TOKEN")).toBe("token-1");
  });
});
