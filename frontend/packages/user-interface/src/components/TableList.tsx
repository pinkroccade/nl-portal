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
import { Paragraph } from "@utrecht/component-library-react";
import SectionHeader from "./SectionHeader";
import Skeleton from "./Skeleton";
import Table, { Cell, CellObject } from "./Table";
import styles from "./TableList.module.scss";
import { useIntl } from "react-intl";
import { Pagination } from "@gemeente-denhaag/pagination";
import { ArrowRightIcon } from "@gemeente-denhaag/icons";
import classNames from "classnames";
import { listViewHeight } from "../constants/skeleton";

interface Props {
  loading?: boolean;
  error?: boolean;
  errorTranslationId?: string;
  emptyTranslationId?: string;
  titleTranslationId?: string | null;
  readMoreLink?: string;
  readMoreTranslationId?: string | null;
  totalAmount?: number;
  headers?: Cell[];
  rows?: CellObject[][];
  index?: number;
  indexLimit?: number;
  onChange?: (index: number) => void;
  className?: string;
  children?: React.ReactNode;
}

const TableList = ({
  loading,
  error,
  errorTranslationId = "tableList.fetchError",
  emptyTranslationId = "tableList.empty",
  titleTranslationId = "tableList.title",
  readMoreLink,
  readMoreTranslationId = "tableList.viewAll",
  totalAmount,
  headers: hdrs,
  rows: rws,
  index,
  indexLimit,
  onChange,
  className,
  children,
}: Props) => {
  const intl = useIntl();
  const hasLink = Boolean(rws?.flat().find((r) => r.href));
  const headers =
    hasLink && hdrs
      ? [
          ...hdrs,
          { className: styles["table-list__icon"], children: undefined },
        ]
      : [...(hdrs || [])];
  const rows =
    rws &&
    rws.map((row) =>
      row.find((r) => r.href)
        ? [
            ...row,
            {
              href: row[0].href,
              className: styles["table-list__icon"],
              children: (
                <div className={styles["table-list__arrow"]}>
                  <span className={styles["table-list__link-label"]}>
                    {intl.formatMessage({ id: "tableList.link" })}
                  </span>
                  <ArrowRightIcon />
                </div>
              ),
            },
          ]
        : row,
    );
  const title = titleTranslationId
    ? intl.formatMessage({ id: titleTranslationId })
    : undefined;
  const subTitle =
    totalAmount && readMoreTranslationId
      ? intl.formatMessage(
          { id: readMoreTranslationId },
          { total: totalAmount },
        )
      : undefined;
  const errorMessage = intl.formatMessage({ id: errorTranslationId });
  const emptyMessage = intl.formatMessage({ id: emptyTranslationId });
  const sectionClassNames = classNames(styles["table-list"], className);

  if (!loading) {
    if (error)
      return (
        <section className={sectionClassNames}>
          <SectionHeader title={title} />
          <Paragraph>{errorMessage}</Paragraph>
        </section>
      );

    if (!rows || rows.length === 0)
      return (
        <section className={sectionClassNames}>
          <SectionHeader
            title={title}
            subTitle={subTitle}
            href={readMoreLink}
          />
          <Paragraph>{emptyMessage}</Paragraph>
          {children && (
            <div className={styles["table-list__children"]}>{children}</div>
          )}
        </section>
      );
  }

  return (
    <section className={sectionClassNames}>
      <SectionHeader title={title} subTitle={subTitle} href={readMoreLink} />
      {loading ? (
        <>
          {[...Array(3)].map((_, index) => (
            <Skeleton key={index} height={listViewHeight} />
          ))}
        </>
      ) : (
        <Table headers={headers} rows={rows} />
      )}
      {indexLimit ? (
        <Pagination
          className={`denhaag-pagination--center ${styles["table-list__pagination"]}`}
          index={index}
          indexLimit={indexLimit}
          onChange={onChange}
        />
      ) : null}
      {children && (
        <div className={styles["table-list__children"]}>{children}</div>
      )}
    </section>
  );
};

export default TableList;
