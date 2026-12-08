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
import { NavigationItem } from "@nl-portal/nl-portal-user-interface";
import {
  ArchiveIcon,
  CheckCircleIcon,
  GridIcon,
  InboxIcon,
  TrashIcon,
  UserIcon,
} from "@gemeente-denhaag/icons";
import { paths } from "./paths";

export const menuItems: NavigationItem[][] = [
  [
    {
      titleTranslationKey: "overview",
      path: paths.overview,
      icon: GridIcon,
    },
  ],
  [
    {
      titleTranslationKey: "tasks",
      path: paths.tasks,
      icon: CheckCircleIcon,
      module: "taak",
    },
    {
      titleTranslationKey: "messages",
      path: paths.messages,
      icon: InboxIcon,
      hasMessagesCount: true,
      module: "berichten",
    },
    {
      titleTranslationKey: "cases",
      path: paths.cases,
      icon: ArchiveIcon,
      module: "zaken",
    },
  ],
  // Mijn afval is een domeinspecifieke module en staat daarom in een eigen groep, gescheiden door een lijn.
  [
    {
      titleTranslationKey: "afval",
      path: paths.afval,
      icon: TrashIcon,
      module: "afval",
      alleenBurger: true,
    },
  ],
  [
    {
      titleTranslationKey: "account",
      path: paths.account,
      icon: UserIcon,
      showInQuickLinks: true,
    },
  ],
];
