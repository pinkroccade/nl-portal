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
import { act } from "react";
import { createRoot, Root as ReactRoot } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import Root from "./Root";

const { config } = vi.hoisted(() => ({
  config: {} as { GRAPHQL_URI?: string; REST_URI?: string },
}));

vi.mock("./constants/config", () => ({ config }));

// Een lege RouterProvider-stub: de routes en de aanmelding zijn hier niet het onderwerp.
vi.mock("@nl-portal/nl-portal-user-interface", async (importOriginal) => ({
  ...(await importOriginal<object>()),
  RouterProvider: () => <div>router geladen</div>,
}));

(
  globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }
).IS_REACT_ACT_ENVIRONMENT = true;

const container = document.createElement("div");
let reactRoot: ReactRoot | undefined;

const toon = async () => {
  reactRoot = createRoot(container);
  await act(async () => {
    reactRoot!.render(<Root />);
  });
};

describe("Root", () => {
  beforeEach(() => {
    vi.spyOn(console, "error").mockImplementation(() => {});
  });

  afterEach(async () => {
    await act(async () => reactRoot?.unmount());
    vi.restoreAllMocks();
  });

  it("toont de foutpagina in plaats van de router als GRAPHQL_URI ontbreekt", async () => {
    config.GRAPHQL_URI = undefined;
    config.REST_URI = "";

    await toon();

    expect(container.textContent).toContain("Er ging iets mis");
    expect(container.textContent).not.toContain("router geladen");
  });

  it("toont de router en niet de foutpagina als de configuratie compleet is", async () => {
    config.GRAPHQL_URI = "/graphql";
    config.REST_URI = "/api";

    await toon();

    expect(container.textContent).toContain("router geladen");
    expect(container.textContent).not.toContain("Er ging iets mis");
  });
});
