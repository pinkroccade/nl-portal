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
import { useState } from "react";
import { FormattedMessage, useIntl } from "react-intl";
import { GetTakenV2Document, TaakV2 } from "@nl-portal/nl-portal-api";
import ModuleList from "../components/ModuleList";
import Task from "../components/Task";
import PageHeader from "../components/PageHeader";
import PageGrid from "../components/PageGrid";
import SearchForm from "../components/SearchForm";
import useModuleQuery from "../hooks/useModuleQuery";

const TasksPage = () => {
  const intl = useIntl();
  const { data, loading, fout, refetch } = useModuleQuery(
    "taak",
    GetTakenV2Document,
  );
  const tasks = data?.getTakenV2.content as TaakV2[] | undefined;
  // GetTakenV2 heeft geen veld voor het huidige paginanummer (anders dan bijvoorbeeld getOpenProducten), dus de pagina-index
  // staat lokaal in plaats van in het queryresultaat.
  const [pageIndex, setPageIndex] = useState(0);

  const handleFormSubmit = async (searchValue: string) => {
    if (await refetch({ title: searchValue })) setPageIndex(0);
  };

  const onPageChange = async (index: number) => {
    if (await refetch({ pageNumber: index + 1 })) setPageIndex(index);
  };

  return (
    <PageGrid variant="medium">
      <PageHeader
        title={<FormattedMessage id="pageTitles.tasks" />}
      ></PageHeader>
      <SearchForm
        translationId="tasks"
        totalElements={data?.getTakenV2.totalElements ?? 0}
        onSubmit={handleFormSubmit}
      />
      <ModuleList
        loading={loading}
        fout={fout}
        items={tasks}
        renderItem={(task) => (
          <Task key={task.id} task={task} openInContext={true} />
        )}
        emptyMessage={intl.formatMessage({ id: "tasksList.empty" })}
        pagination={{
          index: pageIndex,
          indexLimit: (data?.getTakenV2.totalPages || 1) - 1,
          onChange: onPageChange,
        }}
      />
    </PageGrid>
  );
};

export default TasksPage;
