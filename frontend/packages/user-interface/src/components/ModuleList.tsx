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
import { ReactNode, useEffect, useRef } from "react";
import { Paragraph } from "@utrecht/component-library-react";
import { Pagination } from "@gemeente-denhaag/pagination";
import classnames from "classnames";
import { PortaalFout } from "@nl-portal/nl-portal-api";
import styles from "./ModuleList.module.scss";
import SectionHeader from "./SectionHeader";
import Skeleton from "./Skeleton";
import FoutMelding from "./FoutMelding";
import OnvolledigMelding, { OnvolledigBerichten } from "./OnvolledigMelding";
import type { Onvolledig } from "../utils/onvolledig";
import { listViewHeight } from "../constants/skeleton";

interface Props<T> {
  loading: boolean;
  fout?: PortaalFout;
  items?: T[];
  /**
   * Er is data, maar een deel ontbreekt (`onvolledig` van `useModuleQuery`): de lijst blijft staan en een melding komt erboven.
   * Een lege lijst met `onvolledig` toont nooit `emptyMessage`: leeg is dan niet bewezen.
   */
  onvolledig?: Onvolledig;
  /** Haalt de gegevens opnieuw op (`refetch` van `useModuleQuery`); geeft `false` bij mislukken. Zonder dit heeft de melding geen knop. */
  onOpnieuw?: () => Promise<boolean | void> | void;
  /** Eigen schermteksten voor de melding; standaard de algemene teksten `onvolledig.*`. */
  onvolledigBerichten?: OnvolledigBerichten;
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
  onvolledig,
  onOpnieuw,
  onvolledigBerichten,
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
  const sectieRef = useRef<HTMLElement>(null);
  const herstelFocus = useRef(false);
  // Een fout toont zijn eigen melding (die zegt al dat gegevens onvolledig kunnen zijn); tijdens laden staat het skelet.
  const meldingZichtbaar = Boolean(onvolledig) && !fout && !loading;

  // Focusbeheer (ADR 0028, aanvulling #1116): de melding neemt nooit zelf focus. Verdwijnt hij nadat de gebruiker op "Opnieuw
  // proberen" drukte (gelukt), dan verdwijnt ook de knop met de focus; die gaat dan naar de lijst, zodat Tab daar verder gaat.
  useEffect(() => {
    if (meldingZichtbaar || !herstelFocus.current) return;
    herstelFocus.current = false;
    const actief = document.activeElement;
    if (!actief || actief === document.body) sectieRef.current?.focus();
  }, [meldingZichtbaar]);

  const opnieuw = onOpnieuw
    ? async () => {
        herstelFocus.current = true;
        if ((await onOpnieuw()) === false) herstelFocus.current = false;
      }
    : undefined;
  const melding = onvolledig && (
    <OnvolledigMelding
      onvolledig={onvolledig}
      onOpnieuw={opnieuw}
      berichten={onvolledigBerichten}
    />
  );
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
    if (!fout && !onvolledig && !showEmpty) return null;
    return (
      <section ref={sectieRef} tabIndex={-1} className={styles["module-list"]}>
        {title && <SectionHeader title={title} />}
        {fout ? (
          <>
            <FoutMelding fout={fout} />
            {paginering}
          </>
        ) : onvolledig ? (
          // Leeg met onvolledig is nooit "geen zaken": er kan iets ontbreken.
          melding
        ) : (
          <Paragraph>{emptyMessage}</Paragraph>
        )}
      </section>
    );
  }

  return (
    <section ref={sectieRef} tabIndex={-1} className={styles["module-list"]}>
      {(title || subTitle) && (
        <SectionHeader title={title} subTitle={subTitle} href={href} />
      )}
      {fout && !loading && <FoutMelding fout={fout} onvolledig />}
      {meldingZichtbaar && melding}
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
