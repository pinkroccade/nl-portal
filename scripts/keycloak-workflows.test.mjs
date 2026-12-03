import { test } from "node:test";
import assert from "node:assert/strict";
import { resolve } from "node:path";
import { zetWorkflows } from "./keycloak-workflows.mjs";

test("zet de workflow in het realm van elke tenant van de repo", async () => {
  const calls = [];
  const fetchFn = async (url, init = {}) => {
    calls.push(`${init.method ?? "GET"} ${url}`);
    return { ok: true, json: async () => (url.includes("/workflows") ? [] : { access_token: "t" }), text: async () => "" };
  };
  const gedaan = await zetWorkflows({ root: resolve(import.meta.dirname, ".."), keycloakUrl: "http://kc", wachtwoord: "x", fetchFn });
  assert.ok(gedaan.length >= 1);
  assert.ok(gedaan.every((realm) => calls.includes(`POST http://kc/admin/realms/${realm}/workflows`)));
});
