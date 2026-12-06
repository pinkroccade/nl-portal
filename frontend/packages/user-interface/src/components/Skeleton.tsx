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
import { useIntl } from "react-intl";
import classnames from "classnames";
import styles from "./Skeleton.module.scss";
import {
  default as ReactSkeleton,
  SkeletonProps,
} from "react-loading-skeleton";

// Een <span> en geen <div>: de Skeleton staat ook binnen een <p> of <span>, zoals in StatusHistory en DescriptionListDetail.
const Skeleton = ({ className, ...props }: SkeletonProps) => {
  const intl = useIntl();

  return (
    <span
      className={classnames(styles.skeleton, className)}
      aria-busy
      aria-disabled
      aria-label={intl.formatMessage({ id: "element.loading" })}
    >
      <ReactSkeleton {...props} />
    </span>
  );
};

export default Skeleton;
