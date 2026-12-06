#!/usr/bin/env node
//MISE description="Genereer mise-tasks/agent/opencode.json (OpenCode-config voor agent:uitbesteden) uit de modellijst"
// Genereert mise-tasks/agent/opencode.json (#909). Per T-Systems-model komt er een variant per reasoning-effort
// (`<model>-<effort>`), omdat OpenCode 2.4 met een openai-compatible provider geen `#variant` kent en
// T-Systems zonder effort het maximum neemt. De modeloptie `reasoningEffort` gaat als `reasoning_effort` mee
// (gecontroleerd met een echoserver). Draai na een wijziging: mise run agent:genereer-opencode-config
import { writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

const EFFORTS = ["minimal", "low", "medium", "high"];
const MODELLEN = {
  "GLM-5.4": { name: "GLM 5.4", context: 1_000_000 },
  "DeepSeek-V4.1-Flash": { name: "DeepSeek V4.1 Flash", context: 1_000_000 },
  "Qwen3.8-27B-FP8": { name: "Qwen 3.8 27B", context: 256_000 },
};
// Compaction gebruikt limit.input als venster. Pilot #893 groeide naar 424k tokens context per stap; met een
// venster van 160k vat OpenCode de geschiedenis eerder samen, zodat de kosten per stap begrensd blijven.
const INVOER = 160_000;
const UITVOER = 32_768;

const models = {};
for (const [id, m] of Object.entries(MODELLEN)) {
  const basis = { name: m.name, tool_call: true, limit: { context: m.context, input: INVOER, output: UITVOER } };
  models[id] = basis;
  for (const effort of EFFORTS) {
    models[`${id}-${effort}`] = { ...basis, id, name: `${m.name} (${effort})`, options: { reasoningEffort: effort } };
  }
}

const config = {
  $schema: "https://opencode.ai/config.json",
  provider: {
    tsystems: {
      npm: "@ai-sdk/openai-compatible",
      name: "T-Systems LLM Hub",
      options: { baseURL: "{env:LLM_API_BASE}", apiKey: "{env:LLM_API_KEY}" },
      models,
    },
  },
  model: "tsystems/GLM-5.4-high",
  enabled_providers: ["tsystems"],
  share: "disabled",
  autoupdate: false,
  // Een harde bovengrens op het aantal modelstappen per opdracht (pilot #893: 218 stappen).
  agent: { build: { steps: 80 } },
  permission: {
    edit: "allow",
    read: {
      "*": "allow",
      "*.env": "deny",
      "*.env.*": "deny",
      "**/.env": "deny",
      "**/.env.*": "deny",
      "**/*.env": "deny",
      "**/llm.env": "deny",
      "*.svg": "deny",
      "**/*.svg": "deny",
      "*.log": "deny",
      "**/*.log": "deny",
      "**/node_modules/**": "deny",
      "mise.lock": "deny",
      "**/pnpm-lock.yaml": "deny",
    },
    bash: {
      "*": "deny",
      "mise run *": "allow",
      "mise run agent:*": "deny",
      "mise run pr:*": "deny",
      "mise run sessie:*": "deny",
      "mise run worktree:*": "deny",
      "git diff*": "allow",
      "git status*": "allow",
      "git log*": "allow",
      "git show*": "allow",
      "git branch --show-current": "allow",
    },
    webfetch: "deny",
    websearch: "deny",
    external_directory: "deny",
  },
};

function schrijf(bestand, inhoud) {
  const doel = fileURLToPath(new URL(bestand, import.meta.url));
  writeFileSync(doel, JSON.stringify(inhoud, null, 2) + "\n");
  console.log(`Geschreven: ${doel}`);
}

schrijf("./opencode.json", config);
