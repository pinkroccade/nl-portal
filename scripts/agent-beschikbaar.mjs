#!/usr/bin/env node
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
// Zegt of deze machine kan uitbesteden (`mise run agent:beschikbaar`): "ja" met status 0, of "nee: <reden>" met status 1.
// Toont nooit de sleutel. `/implement` gebruikt dit om te kiezen tussen uitbesteden en zelf bouwen.
import { spawnSync } from "node:child_process";
import { homedir } from "node:os";
import { beschikbaarheid, envBronnen, hoofdcheckout } from "./uitbesteden.mjs";

const worktrees = spawnSync("git", ["worktree", "list", "--porcelain"], { encoding: "utf8" });
const hoofd = hoofdcheckout({ stdout: worktrees.stdout ?? "" });
const { beschikbaar, reden } = beschikbaarheid(envBronnen({ env: process.env, home: homedir(), hoofd }));
console.log(beschikbaar ? "ja" : `nee: ${reden}`);
process.exitCode = beschikbaar ? 0 : 1;
