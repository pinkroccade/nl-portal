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
import { describe, it, expect } from "vitest";
import { useContext } from "react";
import { render, screen } from "@testing-library/react";
import { MockedProvider } from "@apollo/client/testing/react";
import { SessionContext } from "@nl-portal/nl-portal-authentication";
import {
  QUERY_GET_PERSOON_V2,
  GetBedrijfDocument,
  QUERY_GET_USER_DIGITALE_ADRESSEN,
} from "@nl-portal/nl-portal-api";
import UserContext, { UserProvider } from "../../contexts/UserContext";
import FrontendConfigContext from "../../contexts/FrontendConfigContext";
import { Features } from "../../utils/frontend-config";

const koppelingsfout = (query: unknown, correlatieId: string) => ({
  request: { query, variables: {} },
  result: {
    data: null,
    errors: [
      {
        message: "bronsysteem niet bereikbaar",
        extensions: { code: "KOPPELING_FOUT", correlatieId },
      },
    ],
  },
});

const Probe = () => {
  const { username, persoonFout, bedrijfFout, contactFout } =
    useContext(UserContext);
  const fouten = [persoonFout, bedrijfFout, contactFout]
    .map((fout, i) =>
      fout
        ? `${["persoon", "bedrijf", "contact"][i]}:${fout.uitkomst}:${fout.correlatieId}`
        : undefined,
    )
    .filter(Boolean);
  return (
    <>
      <p>naam [{username}]</p>
      <p>{fouten.join(" ")}</p>
    </>
  );
};

const renderUserProvider = (
  mocks: object[],
  sessie: { vertegenwoordigde: "burger" | "bedrijf"; namensEenAnder: boolean },
  modules: Record<string, { enabled: boolean; status: string }> = {},
) =>
  render(
    <FrontendConfigContext.Provider
      value={{
        features: { modules } as unknown as Features,
        markeerModuleUit: () => {},
        ververs: () => Promise.resolve(),
      }}
    >
      <MockedProvider mocks={mocks}>
        <SessionContext.Provider
          value={{
            sessie: { ingelogd: true, ...sessie },
            isCompany: sessie.vertegenwoordigde === "bedrijf",
            isProxy: sessie.namensEenAnder,
            markeerVerlopen: () => {},
            logout: () => {},
          }}
        >
          <UserProvider>
            <Probe />
          </UserProvider>
        </SessionContext.Provider>
      </MockedProvider>
    </FrontendConfigContext.Provider>,
  );

describe("UserProvider", () => {
  it("geeft een koppelingsfout bij het ophalen van de persoon door met het referentienummer", async () => {
    renderUserProvider([koppelingsfout(QUERY_GET_PERSOON_V2, "brp-1234")], {
      vertegenwoordigde: "burger",
      namensEenAnder: true,
    });

    expect(
      await screen.findByText(/persoon:koppelingsfout:brp-1234/),
    ).toBeVisible();
    expect(screen.getByText("naam []")).toBeVisible();
  });

  it("geeft een koppelingsfout bij het ophalen van het bedrijf door met het referentienummer", async () => {
    renderUserProvider([koppelingsfout(GetBedrijfDocument, "kvk-5678")], {
      vertegenwoordigde: "bedrijf",
      namensEenAnder: false,
    });

    expect(
      await screen.findByText(/bedrijf:koppelingsfout:kvk-5678/),
    ).toBeVisible();
  });

  it("haalt de digitale adressen alleen op als openklant aan staat en geeft hun fout door", async () => {
    renderUserProvider(
      [koppelingsfout(QUERY_GET_USER_DIGITALE_ADRESSEN, "ok-9012")],
      { vertegenwoordigde: "burger", namensEenAnder: false },
      { openklant: { enabled: true, status: "up" } },
    );

    expect(
      await screen.findByText(/contact:koppelingsfout:ok-9012/),
    ).toBeVisible();
  });
});
