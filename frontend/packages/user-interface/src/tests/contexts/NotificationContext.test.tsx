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
import { useContext, useEffect } from "react";
import { render, screen, act } from "@testing-library/react";
import { IntlProvider } from "react-intl";
import { createMemoryRouter, RouterProvider } from "react-router";
import NotificationContext, {
  NotificationProvider,
} from "../../contexts/NotificationContext";

let dispatchVanPagina: (
  action: Parameters<
    React.ContextType<typeof NotificationContext>["dispatch"]
  >[0],
) => void;

const Weergave = () => {
  const { state, dispatch } = useContext(NotificationContext);
  useEffect(() => {
    dispatchVanPagina = dispatch;
  }, [dispatch]);
  return <div data-testid="ids">{Object.keys(state).join(",")}</div>;
};

const renderMetRouter = () => {
  const router = createMemoryRouter([
    {
      path: "*",
      element: (
        <IntlProvider locale="nl" messages={{}} onError={() => {}}>
          <NotificationProvider>
            <Weergave />
          </NotificationProvider>
        </IntlProvider>
      ),
    },
  ]);
  render(<RouterProvider router={router} />);
  return (...args: Parameters<typeof router.navigate>) =>
    router.navigate(...args);
};

const melding = (id: string) => ({
  state: {
    notification: { id, variant: "success", titleMessage: { id: "x" } },
  },
});

describe("NotificationProvider", () => {
  it("toont een melding uit de navigatiestatus", async () => {
    const navigeer = renderMetRouter();
    await act(async () => {
      await navigeer("/account", melding("een"));
    });
    expect(screen.getByTestId("ids").textContent).toBe("een");
  });

  it("toont ook een melding bij navigatie naar hetzelfde pad", async () => {
    const navigeer = renderMetRouter();
    await act(async () => {
      await navigeer("/account", melding("een"));
    });
    await act(async () => {
      await navigeer("/account", melding("twee"));
    });
    expect(screen.getByTestId("ids").textContent).toBe("twee");
  });

  it("laat meldingen staan bij een wijziging van alleen de zoekparameters (paginering)", async () => {
    const navigeer = renderMetRouter();
    await act(async () => {
      await navigeer("/account", melding("een"));
    });
    await act(async () => {
      await navigeer("/account?pagina=2");
    });
    expect(screen.getByTestId("ids").textContent).toBe("een");
  });

  it("wist een melding die de pagina zelf zette niet bij een wijziging van alleen de zoekparameters", async () => {
    const navigeer = renderMetRouter();
    await act(async () => {
      await navigeer("/account", melding("een"));
    });
    act(() => {
      dispatchVanPagina({
        type: "CREATE",
        id: "eigen",
        notification: { variant: "error", title: "eigen" },
      });
    });
    await act(async () => {
      await navigeer("/account?pagina=2");
    });
    expect(screen.getByTestId("ids").textContent).toBe("een,eigen");
  });

  it("wist de meldingen van de vorige route bij een ander pad", async () => {
    const navigeer = renderMetRouter();
    await act(async () => {
      await navigeer("/account", melding("een"));
    });
    await act(async () => {
      await navigeer("/zaken");
    });
    expect(screen.getByTestId("ids").textContent).toBe("");
  });
});
