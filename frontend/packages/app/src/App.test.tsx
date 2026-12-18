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
import { act } from "react";
import { createRoot } from "react-dom/client";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";

vi.mock("./constants/config", () => ({
  config: { REST_URI: "/api", GRAPHQL_URI: "/graphql" },
}));

const frontendConfig = {
  theme: { title: "Testgemeente", logo: "", style: "" },
  properties: { themeClass: "" },
  toggles: {},
};

(
  globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }
).IS_REACT_ACT_ENVIRONMENT = true;

describe("App", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("toont /toegankelijkheid zonder inloggen en vraagt geen sessie op", async () => {
    const fetchMock = vi.fn((url: string) =>
      Promise.resolve(
        url.endsWith("/public/frontend")
          ? new Response(JSON.stringify(frontendConfig))
          : new Response("{}", { status: 401 }),
      ),
    );
    vi.stubGlobal("fetch", fetchMock);
    const opslag = new Map<string, string>();
    vi.stubGlobal("localStorage", {
      getItem: (sleutel: string) => opslag.get(sleutel) ?? null,
      setItem: (sleutel: string, waarde: string) => opslag.set(sleutel, waarde),
    });
    const router = createMemoryRouter([{ path: "*", element: <App /> }], {
      initialEntries: ["/toegankelijkheid"],
    });

    const container = document.createElement("div");
    const root = createRoot(container);
    await act(async () => root.render(<RouterProvider router={router} />));

    await vi.waitFor(() => {
      expect(container.querySelector("h1")?.textContent).toBe(
        "Toegankelijkheid van de kleuren",
      );
    });
    await act(async () => root.unmount());
    expect(router.state.location.pathname).toBe("/toegankelijkheid");
    expect(
      fetchMock.mock.calls.some(([url]) => !url.endsWith("/public/frontend")),
    ).toBe(false);
  });
});
