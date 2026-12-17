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
import { beforeAll, describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import {
  MockCaseDetailsPage,
  MockCaseDetailsPageUitAndereBron,
} from "../mock/pages/CaseDetailsPage.mock.tsx";

// De download zelf (een fetch met sessie) is niet waar het hier om gaat, wel het pad dat de pagina meegeeft.
vi.mock("../../components/DocumentsList", () => ({
  default: ({
    documents,
    getDownloadLink,
  }: {
    documents?: { identificatie?: string | null }[];
    getDownloadLink: (document: never) => string;
  }) => (
    <ul>
      {documents?.map((document) => (
        <li key={document.identificatie}>
          {getDownloadLink(document as never)}
        </li>
      ))}
    </ul>
  ),
}));

describe("CaseDetailsPage, downloadpad van documenten", () => {
  beforeAll(() => {
    Object.defineProperty(window, "matchMedia", {
      writable: true,
      value: vi.fn().mockImplementation((query) => ({
        matches: false,
        media: query,
        addEventListener: vi.fn(),
        removeEventListener: vi.fn(),
      })),
    });
  });

  it("gebruikt voor een zaak uit een andere bron de downloadroute met bron", async () => {
    render(MockCaseDetailsPageUitAndereBron());

    expect(
      await screen.findByText(
        /\/zakenapi\/zaakdocument\/vergunningen\/DOCUMENT-2023-0000007124\/content$/,
      ),
    ).toBeVisible();
  });

  it("gebruikt zonder bron in de route de oude route van de hoofdbron", async () => {
    render(MockCaseDetailsPage());

    expect(
      await screen.findByText(
        /\/zakenapi\/zaakdocument\/DOCUMENT-2023-0000007124\/content$/,
      ),
    ).toBeVisible();
    expect(
      screen.queryByText(/zaakdocument\/[^/]+\/DOCUMENT/),
    ).not.toBeInTheDocument();
  });
});
