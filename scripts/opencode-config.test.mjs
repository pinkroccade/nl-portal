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
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const config = JSON.parse(readFileSync(new URL("../mise-tasks/agent/opencode.json", import.meta.url), "utf8"));

test("de OpenCode-config staat git branch --show-current toe en verder geen git branch", () => {
  const bash = config.permission.bash;
  assert.equal(bash["git branch --show-current"], "allow");
  assert.ok(!Object.keys(bash).some((k) => k.startsWith("git branch") && k !== "git branch --show-current"));
  assert.equal(bash["*"], "deny");
});
