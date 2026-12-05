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
// Package direction: which workspace package may import which. The layering is
// app -> user-interface -> api -> authentication; localization is a leaf, and a
// library never imports app. A package may always import itself. Keyed by the
// directory under packages/. Do NOT add eslint-disable comments or extra edges
// to make a build pass: change the allowed direction here, with a test in
// package-boundaries.test.ts, only when the architecture itself changes.
export const allowedPackageDependencies = {
  app: ["api", "authentication", "localization", "user-interface"],
  "user-interface": ["api", "authentication", "localization"],
  api: ["authentication"],
  authentication: [],
  localization: [],
};
