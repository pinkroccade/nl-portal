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
import {
  AccountPage,
  AfvalPage,
  CaseDetailsPage,
  CasesPage,
  EditContactInfoPage,
  MessageDetailsPage,
  MessagesPage,
  NoMatchPage,
  OverviewPage,
  TaskDetailsPage,
  ModuleGate,
  TasksPage,
} from "@nl-portal/nl-portal-user-interface";
import { paths } from "./paths";
import { Navigate } from "react-router";

export const routes = [
  {
    path: paths.overview,
    handle: { label: "breadcrumb.overview" },
    element: <OverviewPage />,
  },
  {
    path: paths.cases,
    handle: { label: "breadcrumb.cases" },
    children: [
      {
        index: true,
        handle: { label: "breadcrumb.cases" },
        element: (
          <ModuleGate module="zaken" fallback={<Navigate to={paths.noMatch} />}>
            <CasesPage />
          </ModuleGate>
        ),
      },
      {
        path: paths.case(),
        handle: { label: "breadcrumb.cases.details" },
        element: (
          <ModuleGate module="zaken" fallback={<Navigate to={paths.noMatch} />}>
            <CaseDetailsPage />
          </ModuleGate>
        ),
      },
      {
        // Zaak uit een niet-hoofdbron: /zaken/<bronsleutel>/<uuid>. De statische route /zaken/zaak/:id wint van deze.
        path: paths.case(":id", ":bron"),
        handle: { label: "breadcrumb.cases.details" },
        element: (
          <ModuleGate module="zaken" fallback={<Navigate to={paths.noMatch} />}>
            <CaseDetailsPage />
          </ModuleGate>
        ),
      },
    ],
  },
  {
    path: paths.tasks,
    handle: { label: "breadcrumb.tasks" },
    children: [
      {
        index: true,
        handle: { label: "breadcrumb.tasks" },
        element: (
          <ModuleGate module="taak" fallback={<Navigate to={paths.noMatch} />}>
            <TasksPage />
          </ModuleGate>
        ),
      },
      {
        path: paths.task(),
        handle: { label: "breadcrumb.tasks.details" },
        element: (
          <ModuleGate module="taak" fallback={<Navigate to={paths.noMatch} />}>
            <TaskDetailsPage />
          </ModuleGate>
        ),
      },
    ],
  },
  {
    path: paths.messages,
    handle: { label: "breadcrumb.messages" },
    children: [
      {
        index: true,
        handle: { label: "breadcrumb.messages" },
        element: (
          <ModuleGate
            module="berichten"
            fallback={<Navigate to={paths.noMatch} />}
          >
            <MessagesPage />
          </ModuleGate>
        ),
      },
      {
        path: paths.message(),
        handle: { label: "breadcrumb.messages.details" },
        element: (
          <ModuleGate
            module="berichten"
            fallback={<Navigate to={paths.noMatch} />}
          >
            <MessageDetailsPage />
          </ModuleGate>
        ),
      },
    ],
  },
  {
    path: paths.afval,
    handle: { label: "breadcrumb.afval" },
    children: [
      {
        index: true,
        handle: { label: "breadcrumb.afval" },
        element: (
          <ModuleGate
            module="afval"
            alleenBurger
            fallback={<Navigate to={paths.noMatch} />}
          >
            <AfvalPage />
          </ModuleGate>
        ),
      },
    ],
  },
  {
    path: paths.account,
    handle: { label: "breadcrumb.account" },
    children: [
      {
        index: true,
        handle: { label: "breadcrumb.account" },
        element: <AccountPage />,
      },
      {
        path: paths.changeContactInfo(),
        handle: { label: "breadcrumb.account.editContactInfo" },
        element: <EditContactInfoPage />,
      },
    ],
  },
  {
    path: paths.noMatch,
    handle: { label: "breadcrumb.noMatch" },
    element: <NoMatchPage contactLink={{ target: "_blank" }} />,
  },
  {
    path: "*",
    handle: { label: "breadcrumb.noMatch" },
    element: <Navigate to={paths.noMatch} />,
  },
];
