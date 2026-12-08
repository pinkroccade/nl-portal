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
import { describe, it, expect, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import TestProvider, { testPaths as paths } from "../../providers/TestProvider";
import {
  GetPortaalFormulierByIdV2Document,
  GetFormDefinitionByTaskIdDocument,
} from "@nl-portal/nl-portal-api";

// De formio-Webform kan niet renderen in jsdom (de templates ontbreken); een stub staat voor het formulier.
// Deze stub test alleen de takkeuze van de pagina, niet formio zelf.
vi.mock("@formio/react", () => ({
  Form: () => <form data-testid="form" />,
}));

import TaskDetailsPage from "../../pages/TaskDetailsPage.tsx";

const taskId = "021118b9-bc59-11ee-b651-366634c97df6";

describe("TaskDetailsPage", () => {
  it("is truthy", () => {
    expect(TaskDetailsPage).toBeTruthy();
  });

  describe("when fetching the form definition fails", () => {
    it("toont de foutmelding op het scherm", async () => {
      const taskMock = {
        request: {
          query: GetPortaalFormulierByIdV2Document,
          variables: { id: taskId },
        },
        result: {
          data: {
            getTaakByIdV2: {
              id: taskId,
              portaalformulier: { data: {} },
              titel: "OPEN TAAK 1",
              status: "OPEN",
              verloopdatum: null,
              __typename: "TaakV2",
            },
          },
        },
      };
      const formDefinitionErrorMock = {
        request: {
          query: GetFormDefinitionByTaskIdDocument,
          variables: { taskId },
        },
        error: new Error("Network error"),
      };

      render(
        <TestProvider
          mocks={[taskMock, formDefinitionErrorMock]}
          routes={[{ path: paths.task(), element: <TaskDetailsPage /> }]}
          initialIndex={0}
          initialEntries={[paths.task(taskId)]}
        />,
      );

      // De pagina toont eerst kort de standaardmelding; wacht tot de fout van de query er staat.
      await waitFor(() =>
        expect(
          screen.getByText(
            "Er ging iets niet goed, probeer het later opnieuw.",
          ),
        ).toBeVisible(),
      );
    });
  });

  const taakMock = (status: string) => ({
    request: {
      query: GetPortaalFormulierByIdV2Document,
      variables: { id: taskId },
    },
    result: {
      data: {
        getTaakByIdV2: {
          id: taskId,
          portaalformulier: { data: {} },
          titel: "OPEN TAAK 1",
          status,
          verloopdatum: null,
          __typename: "TaakV2",
        },
      },
    },
  });

  const renderTaskDetailsPage = (
    mocks: Parameters<typeof TestProvider>[0]["mocks"],
  ) =>
    render(
      <TestProvider
        mocks={mocks}
        routes={[{ path: paths.task(), element: <TaskDetailsPage /> }]}
        initialIndex={0}
        initialEntries={[paths.task(taskId)]}
      />,
    );

  describe("when fetching the task fails", () => {
    it("toont een foutmelding en niet 'Taak is afgerond'", async () => {
      renderTaskDetailsPage([
        {
          request: {
            query: GetPortaalFormulierByIdV2Document,
            variables: { id: taskId },
          },
          error: new Error("Network error"),
        },
      ]);

      expect(await screen.findByRole("alert")).toBeVisible();
      expect(screen.queryByText("Taak is afgerond")).not.toBeInTheDocument();
    });
  });

  describe("when the task is missing without an error", () => {
    it("toont de foutmelding en niet 'Taak is afgerond'", async () => {
      renderTaskDetailsPage([
        {
          request: {
            query: GetPortaalFormulierByIdV2Document,
            variables: { id: taskId },
          },
          result: {
            data: { getTaakByIdV2: null },
          },
        },
      ]);

      expect(
        await screen.findByText(
          "Er ging iets niet goed, probeer het later opnieuw.",
        ),
      ).toBeVisible();
      expect(screen.queryByText("Taak is afgerond")).not.toBeInTheDocument();
    });
  });

  describe("when the task is loaded with a status other than Open", () => {
    it("toont 'Taak is afgerond'", async () => {
      renderTaskDetailsPage([taakMock("AFGEROND")]);

      expect(await screen.findByText("Taak is afgerond")).toBeVisible();
      expect(
        screen.queryByText(
          "Er ging iets niet goed, probeer het later opnieuw.",
        ),
      ).not.toBeInTheDocument();
    });
  });

  describe("when the task is loaded with status Open", () => {
    it("toont het formulier", async () => {
      renderTaskDetailsPage([
        taakMock("OPEN"),
        {
          request: {
            query: GetFormDefinitionByTaskIdDocument,
            variables: { taskId },
          },
          result: {
            data: {
              getFormDefinitionByTaskId: {
                formDefinition: {
                  title: "Formulier",
                  display: "form",
                  components: [],
                },
              },
            },
          },
        },
      ]);

      expect(await screen.findByTestId("form")).toBeVisible();
      expect(screen.getByText("OPEN TAAK 1")).toBeVisible();
      expect(screen.queryByText("Taak is afgerond")).not.toBeInTheDocument();
      expect(
        screen.queryByText(
          "Er ging iets niet goed, probeer het later opnieuw.",
        ),
      ).not.toBeInTheDocument();
    });
  });

  it("toont bij een koppelingsfout op de formulierdefinitie het referentienummer", async () => {
    const taskMock = {
      request: {
        query: GetPortaalFormulierByIdV2Document,
        variables: { id: taskId },
      },
      result: {
        data: {
          getTaakByIdV2: {
            id: taskId,
            portaalformulier: { data: {} },
            titel: "OPEN TAAK 1",
            status: "OPEN",
            verloopdatum: null,
            __typename: "TaakV2",
          },
        },
      },
    };
    const koppelingsfoutMock = {
      request: {
        query: GetFormDefinitionByTaskIdDocument,
        variables: { taskId },
      },
      result: {
        data: null,
        errors: [
          {
            message: "Formulierenbron niet bereikbaar",
            extensions: {
              code: "KOPPELING_FOUT",
              correlatieId: "f0rm-7e57-0712",
            },
          },
        ],
      },
    };

    render(
      <TestProvider
        mocks={[taskMock, koppelingsfoutMock]}
        routes={[{ path: paths.task(), element: <TaskDetailsPage /> }]}
        initialIndex={0}
        initialEntries={[paths.task(taskId)]}
      />,
    );

    expect(await screen.findByText("f0rm-7e57-0712")).toBeVisible();
  });
});
