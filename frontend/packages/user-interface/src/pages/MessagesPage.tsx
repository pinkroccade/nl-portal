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
import { FormattedMessage, useIntl } from "react-intl";
import PageGrid from "../components/PageGrid";
import PageHeader from "../components/PageHeader";
import ModuleList from "../components/ModuleList";
import Message from "../components/Message";
import Table from "../components/Table";
import { Bericht, GetBerichtenDocument } from "@nl-portal/nl-portal-api";
import SearchForm from "../components/SearchForm";
import { listViewHeight } from "../constants/skeleton";
import useModuleQuery from "../hooks/useModuleQuery";

const MessagesPage = () => {
  const intl = useIntl();
  const { data, loading, fout, refetch } = useModuleQuery(
    "berichten",
    GetBerichtenDocument,
    {
      variables: { pageSize: 10 },
      fetchPolicy: "cache-and-network",
    },
  );
  const messages = data?.getBerichten.content as Bericht[] | undefined;

  const handleFormSubmit = async (searchValue: string) => {
    await refetch({ onderwerp: searchValue });
  };

  const onPageChange = async (index: number) => {
    await refetch({ pageNumber: index + 1 });
  };

  return (
    <PageGrid variant="medium">
      <PageHeader
        title={intl.formatMessage({ id: "pageTitles.messages" })}
      ></PageHeader>
      <SearchForm
        translationId="messages"
        totalElements={data?.getBerichten.totalElements ?? 0}
        onSubmit={handleFormSubmit}
      />
      <ModuleList
        loading={loading}
        fout={fout}
        items={messages}
        renderItem={(message) => <Message key={message.id} message={message} />}
        emptyMessage={intl.formatMessage({ id: "messagesList.empty" })}
        skeleton={{ aantal: 3, hoogte: listViewHeight }}
        itemsHeader={
          <Table
            headers={[
              {
                key: "subject",
                head: true,
                children: <FormattedMessage id="messagesList.subject" />,
              },
              {
                key: "date",
                head: true,
                className: "denhaag-table__cell--align-end",
                children: <FormattedMessage id="messagesList.date" />,
              },
            ]}
          />
        }
        pagination={{
          indexLimit:
            data?.getBerichten.totalPages && data.getBerichten.totalPages - 1,
          onChange: onPageChange,
        }}
      />
    </PageGrid>
  );
};

export default MessagesPage;
