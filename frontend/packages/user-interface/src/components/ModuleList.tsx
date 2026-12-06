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
import { ReactNode } from "react";
import { Paragraph } from "@utrecht/component-library-react";
import { Pagination } from "@gemeente-denhaag/pagination";
import classnames from "classnames";
import { PortaalFout } from "@nl-portal/nl-portal-api";
import styles from "./ModuleList.module.scss";
import SectionHeader from "./SectionHeader";
import Skeleton from "./Skeleton";
import FoutMelding from "./FoutMelding";
import { listViewHeight } from "../constants/skeleton";

interface Props<T> {
  loading: boolean;
  fout?: PortaalFout;
  items?: T[];
  /** Rendert één item, met een `key`. */
  renderItem: (item: T) => ReactNode;
  emptyMessage: string;
  /** Zonder items en zonder fout niets tonen in plaats van `emptyMessage`. */
  showEmpty?: boolean;
  title?: string;
  subTitle?: string;
  href?: string;
  /** Kop boven de items, bijvoorbeeld de kolomkoppen van een tabel; niet bij een lege lijst of een fout zonder data. */
  itemsHeader?: ReactNode;
  /** `raster`: twee kolommen vanaf desktop, zoals de zaakkaarten. */
  layout?: "lijst" | "raster";
  skeleton?: { aantal: number; hoogte: number };
  pagination?: {
    index?: number;
    indexLimit?: number;
    onChange?: (index: number) => void;
  };
}

/**
 * De ene lijst voor moduledata (ADR 0028, besluit 2): laden, leeg, fout en paginatie op één plek. Hij krijgt de uitkomst van
 * `useModuleQuery` en een `renderItem`; een fout met deeldata toont de items met de melding dat ze onvolledig kunnen zijn.
 */
const ModuleList = <T,>({
  loading,
  fout,
  items,
  renderItem,
  emptyMessage,
  showEmpty = true,
  title,
  subTitle,
  href,
  itemsHeader,
  layout = "lijst",
  skeleton = { aantal: 3, hoogte: listViewHeight },
  pagination,
}: Props<T>) => {
  const heeftItems = Boolean(items && items.length > 0);
  // Ook bij een mislukte pagina blijft de paginering staan, zodat de gebruiker terug kan.
  const paginering = pagination?.indexLimit ? (
    <Pagination
      className={`denhaag-pagination--center ${styles["module-list__pagination"]}`}
      index={pagination.index}
      indexLimit={pagination.indexLimit}
      onChange={pagination.onChange}
    />
  ) : null;

  if (!loading && !heeftItems) {
    if (!fout && !showEmpty) return null;
    return (
      <section className={styles["module-list"]}>
        {title && <SectionHeader title={title} />}
        {fout ? (
          <>
            <FoutMelding fout={fout} />
            {paginering}
          </>
        ) : (
          <Paragraph>{emptyMessage}</Paragraph>
        )}
      </section>
    );
  }

  return (
    <section className={styles["module-list"]}>
      {(title || subTitle) && (
        <SectionHeader title={title} subTitle={subTitle} href={href} />
      )}
      {fout && !loading && <FoutMelding fout={fout} onvolledig />}
      {itemsHeader}
      <div
        className={classnames({
          [styles["module-list__raster"]]: layout === "raster",
        })}
      >
        {loading
          ? [...Array(skeleton.aantal)].map((_, index) => (
              <Skeleton key={index} height={skeleton.hoogte} />
            ))
          : items?.map(renderItem)}
      </div>
      {paginering}
    </section>
  );
};

export default ModuleList;
