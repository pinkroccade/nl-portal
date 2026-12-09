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
import React from "react";

export type NavigationItem = {
  titleTranslationKey: string;
  path: string;
  icon: React.ElementType;
  hasMessagesCount?: boolean;
  themeSlug?: string;
  /** De backendmodule waar dit menu-item van afhangt; staat de module uit, dan verdwijnt het item. */
  module?: string;
  /** Alleen voor een burger: bij een bedrijf (eHerkenning, KvK) verdwijnt het item, ook als de module aan staat. */
  alleenBurger?: boolean;
  showInQuickLinks?: boolean;
};
