import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { genereerWorkflow, pasWorkflowToe, WORKFLOW_NAAM } from "./workflow.mjs";

describe("genereerWorkflow", () => {
  it("verwijdert de gebruiker standaard na 24 uur", () => {
    const yaml = genereerWorkflow({ tenant: {} });
    assert.match(yaml, /on: user-authenticated/);
    assert.match(yaml, /uses: delete-user\n\s+after: PT24H/);
  });
  it("neemt de bewaartermijn van de tenant over", () => {
    assert.match(genereerWorkflow({ tenant: { accountBewaartermijn: "P7D" } }), /after: P7D/);
  });
  it("weigert een termijn korter dan de absolute sessieduur", () => {
    assert.throws(() => genereerWorkflow({ tenant: { accountBewaartermijn: "PT2H" } }), /korter dan de absolute sessieduur/);
    assert.throws(() => genereerWorkflow({ tenant: { accountBewaartermijn: "PT5H", sessie: { absoluut: "PT6H" } } }), /korter/);
  });
  it("weigert een ongeldige duur", () => {
    assert.throws(() => genereerWorkflow({ tenant: { accountBewaartermijn: "24 uur" } }), /Ongeldige duur/);
  });
});

describe("pasWorkflowToe", () => {
  it("verwijdert een bestaande workflow met dezelfde naam en maakt de nieuwe aan", async () => {
    const calls = [];
    const fetchFn = async (url, init = {}) => {
      calls.push(`${init.method ?? "GET"} ${url}`);
      return { ok: true, json: async () => [{ id: "a", name: WORKFLOW_NAAM }, { id: "b", name: "andere" }], text: async () => "" };
    };
    await pasWorkflowToe({ keycloakUrl: "http://kc", realm: "portal", yaml: "x", token: "t", fetchFn });
    assert.deepEqual(calls, ["GET http://kc/admin/realms/portal/workflows", "DELETE http://kc/admin/realms/portal/workflows/a", "POST http://kc/admin/realms/portal/workflows"]);
  });
});
