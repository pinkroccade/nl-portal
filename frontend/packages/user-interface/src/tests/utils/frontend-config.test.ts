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
import {
  applyFrontendTheme,
  type Features,
  loadAndApplyFrontendConfig,
  loadFrontendConfig,
} from "../../utils/frontend-config";

const featuresResponse = {
  theme: { logo: "logo.svg", style: ".x{}" },
  properties: { themeClass: "gemeente-thema" },
  toggles: { openProductEnabled: false },
};

const okRespons = () =>
  ({
    ok: true,
    status: 200,
    json: () => Promise.resolve(structuredClone(featuresResponse)),
  }) as unknown as Response;

const stubFetch = (impl: (...args: unknown[]) => unknown) => {
  const mock = vi.fn(impl);
  vi.stubGlobal("fetch", mock);
  return mock;
};

const snelleOpties = { pogingen: 3, wachttijdMs: 0, timeoutMs: 50 };

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("loadFrontendConfig", () => {
  it("geeft de respons van de backend ongewijzigd door", async () => {
    stubFetch(() => Promise.resolve(okRespons()));

    const features = await loadFrontendConfig("/api", snelleOpties);

    expect(features).toEqual(featuresResponse);
  });

  it("probeert het opnieuw na een mislukte poging en slaagt alsnog", async () => {
    let aanroepen = 0;
    const fetchMock = stubFetch(() => {
      aanroepen += 1;
      return aanroepen === 1
        ? Promise.reject(new Error("Network error"))
        : Promise.resolve(okRespons());
    });

    const features = await loadFrontendConfig("/api", snelleOpties);

    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(features.theme.logo).toBe("logo.svg");
  });

  it("gooit de laatste fout nadat alle pogingen op zijn", async () => {
    const fetchMock = stubFetch(() =>
      Promise.reject(new Error("Network error")),
    );

    await expect(loadFrontendConfig("/api", snelleOpties)).rejects.toThrow(
      "Network error",
    );
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });

  it("herhaalt ook na een foutstatus van de backend", async () => {
    const fetchMock = stubFetch(() =>
      Promise.resolve({ ok: false, status: 503 } as Response),
    );

    await expect(loadFrontendConfig("/api", snelleOpties)).rejects.toThrow(
      "503",
    );
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });

  it("herhaalt niet na een 4xx: een volgende poging levert hetzelfde op", async () => {
    const fetchMock = stubFetch(() =>
      Promise.resolve({ ok: false, status: 404 } as Response),
    );

    await expect(loadFrontendConfig("/api", snelleOpties)).rejects.toThrow(
      "404",
    );
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("herhaalt niet als de respons geen geldige JSON is", async () => {
    const fetchMock = stubFetch(() =>
      Promise.resolve({
        ok: true,
        status: 200,
        json: () => Promise.reject(new SyntaxError("Unexpected token <")),
      } as unknown as Response),
    );

    await expect(loadFrontendConfig("/api", snelleOpties)).rejects.toThrow(
      "could not be parsed",
    );
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("breekt een poging af bij een time-out in plaats van te blijven hangen", async () => {
    const fetchMock = stubFetch(
      (_input: unknown, init: unknown) =>
        new Promise((_resolve, reject) => {
          const signal = (init as RequestInit).signal as AbortSignal;
          signal.addEventListener("abort", () => {
            reject(signal.reason as Error);
          });
        }),
    );

    await expect(
      loadFrontendConfig("/api", {
        pogingen: 1,
        wachttijdMs: 0,
        timeoutMs: 10,
      }),
    ).rejects.toThrow("timed out");
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("stuurt het sessiecookie mee en vraagt het publieke pad op", async () => {
    const fetchMock = stubFetch(() => Promise.resolve(okRespons()));

    await loadFrontendConfig("/api", snelleOpties);

    expect(fetchMock).toHaveBeenCalledWith(
      "/api/public/frontend",
      expect.objectContaining({ credentials: "same-origin" }),
    );
  });
});

describe("loadAndApplyFrontendConfig", () => {
  it("past het thema toe en geeft de features terug", async () => {
    stubFetch(() => Promise.resolve(okRespons()));

    const features = await loadAndApplyFrontendConfig("/api", snelleOpties);

    expect(features.theme.logo).toBe("logo.svg");
    expect(
      document.querySelector("style#nl-portal-frontend-theme")?.textContent,
    ).toBe(".x{}");
    expect(document.documentElement.classList.contains("gemeente-thema")).toBe(
      true,
    );
  });
});

describe("applyFrontendTheme: favicon", () => {
  const STANDAARD = "../pwa/favicon-196.png";
  const metFavicon = (favicon?: string) =>
    ({
      ...structuredClone(featuresResponse),
      theme: { logo: "logo.svg", style: ".x{}", favicon },
    }) as unknown as Features;
  const iconen = () =>
    document.head.querySelectorAll<HTMLLinkElement>("link[rel=icon]");

  beforeEach(() => {
    document.head.innerHTML = `<link rel="icon" type="image/png" sizes="196x196" href="${STANDAARD}" />`;
  });

  it("zet de favicon van de tenant op het enige icon-element", () => {
    applyFrontendTheme(metFavicon("/api/public/tenant-assets/favicon.svg"));

    expect(iconen()).toHaveLength(1);
    expect(iconen()[0].getAttribute("href")).toBe(
      "/api/public/tenant-assets/favicon.svg",
    );
    expect(iconen()[0].getAttribute("type")).toBe("image/svg+xml");
    expect(iconen()[0].hasAttribute("sizes")).toBe(false);
  });

  it("leidt het type af uit een data-URI", () => {
    applyFrontendTheme(metFavicon("data:image/svg+xml,%3Csvg%2F%3E"));

    expect(iconen()[0].getAttribute("type")).toBe("image/svg+xml");
  });

  it("laat het type weg als het niet te bepalen is", () => {
    applyFrontendTheme(metFavicon("/api/public/tenant-assets/favicon"));

    expect(iconen()[0].hasAttribute("type")).toBe(false);
  });

  it("verdubbelt het element niet bij een tweede toepassing", () => {
    applyFrontendTheme(metFavicon("/a/een.png"));
    applyFrontendTheme(metFavicon("/a/twee.png"));

    expect(iconen()).toHaveLength(1);
    expect(iconen()[0].getAttribute("href")).toBe("/a/twee.png");
  });

  it.each([undefined, ""])(
    "houdt de standaardfavicon bij favicon %j",
    (favicon) => {
      applyFrontendTheme(metFavicon(favicon));

      expect(iconen()).toHaveLength(1);
      expect(iconen()[0].getAttribute("href")).toBe(STANDAARD);
      expect(iconen()[0].getAttribute("type")).toBe("image/png");
    },
  );

  it("maakt een icon-element aan als de pagina er geen heeft", () => {
    document.head.innerHTML = "";

    applyFrontendTheme(metFavicon("/a/een.png"));

    expect(iconen()).toHaveLength(1);
  });
});
