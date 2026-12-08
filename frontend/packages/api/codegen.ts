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
import type { CodegenConfig } from "@graphql-codegen/cli";
import { readFileSync } from "node:fs";
import { scalarConfig } from "./src/constants/scalars";

const backend = "../../../backend";

// backend/graphql declareert `type Query {}` en `type Mutation {}` leeg (Spring GraphQL accepteert dat, de
// referentie-parser niet); de modules breiden ze uit. Zonder lege accolades is het geldige SDL.
const basisschema = readFileSync(
  `${backend}/graphql/src/main/resources/graphql/schemas.graphqls`,
  "utf8",
).replace(/\{\s*\}/g, "");

const config: CodegenConfig = {
  overwrite: true,
  noSilentErrors: true,
  schema: [
    basisschema,
    `${backend}/**/src/main/resources/graphql/*.graphqls`,
    `!${backend}/graphql/**`,
  ],
  documents: "./src/{fragments,mutations,queries}/**/*.{ts,tsx}",
  generates: {
    "src/generated/types.ts": {
      plugins: ["typescript"],
      config: {
        ...scalarConfig,
        useTypeImports: true,
      },
    },
    "src/generated/graphql.ts": {
      plugins: ["typescript-operations", "typed-document-node"],
      config: {
        ...scalarConfig,
        enumType: "native",
        importSchemaTypesFrom: "./src/generated/types.ts",
        useTypeImports: true,
      },
    },
  },
};

export default config;
