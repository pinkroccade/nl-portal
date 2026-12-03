import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { genereerWorkflow, pasWorkflowToe, termijnVoor, WORKFLOW_NAAM } from "./workflow.mjs";

describe("genereerWorkflow", () => {
  it("verwijdert de gebruiker standaard na 24 uur", () => {
    const yaml = genereerWorkflow({});
    assert.match(yaml, /on: user-authenticated/);
    assert.match(yaml, /uses: delete-user\n\s+after: PT24H/);
  });
  it("neemt de opgegeven bewaartermijn over", () => {
    assert.match(genereerWorkflow({ termijn: "P7D" }), /after: P7D/);
  });
  it("weigert een termijn korter dan de absolute sessieduur", () => {
    assert.throws(() => genereerWorkflow({ termijn: "PT2H" }), /korter dan de absolute sessieduur/);
    assert.throws(() => genereerWorkflow({ termijn: "PT5H", tenant: { sessie: { absoluut: "PT6H" } } }), /korter/);
  });
  it("weigert een ongeldige duur", () => {
    assert.throws(() => genereerWorkflow({ termijn: "24 uur" }), /Ongeldige duur/);
  });
});

describe("termijnVoor", () => {
  it("gebruikt de standaard zonder omgevingsvariabelen", () => {
    assert.equal(termijnVoor("portal", {}), "PT24H");
  });
  it("neemt de algemene waarde en laat een waarde per realm voorgaan", () => {
    const env = { KEYCLOAK_BEWAARTERMIJN: "P2D", KEYCLOAK_BEWAARTERMIJN_NLPORTAL: "P7D" };
    assert.equal(termijnVoor("nlportal", env), "P7D");
    assert.equal(termijnVoor("00000099000000000002", env), "P2D");
  });
});

const basis = "http://kc/admin/realms/portal/workflows";
const YAML = "name: bsn-opruimen\non: user-authenticated\nsteps:\n  - uses: delete-user\n    after: PT24H\n";
const maakFetch = (bestaand) => {
  const calls = [];
  const fetchFn = async (url, init = {}) => {
    calls.push(`${init.method ?? "GET"} ${url}`);
    return { ok: true, json: async () => bestaand, text: async () => "" };
  };
  return { calls, fetchFn };
};
const gelijk = { id: "a", name: WORKFLOW_NAAM, on: "user-authenticated", steps: [{ uses: "delete-user", after: "PT24H", id: "s1" }] };
const run = (bestaand, yaml = YAML) => {
  const { calls, fetchFn } = maakFetch(bestaand);
  return pasWorkflowToe({ keycloakUrl: "http://kc", realm: "portal", yaml, token: "t", fetchFn }).then(() => calls);
};

describe("pasWorkflowToe", () => {
  it("maakt de workflow aan als hij ontbreekt", async () => {
    assert.deepEqual(await run([{ id: "b", name: "andere" }]), [`GET ${basis}`, `POST ${basis}`]);
  });
  it("doet niets als de definitie gelijk is (geen DELETE, de ingeplande verwijderingen blijven)", async () => {
    assert.deepEqual(await run([gelijk]), [`GET ${basis}`]);
  });
  it("werkt bij met PUT als de definitie verschilt, zonder te verwijderen", async () => {
    const calls = await run([{ ...gelijk, steps: [{ uses: "delete-user", after: "PT30H", id: "s1" }] }]);
    assert.deepEqual(calls, [`GET ${basis}`, `PUT ${basis}/a`]);
  });
  it("beschouwt een andere trigger als verschil", async () => {
    assert.deepEqual(await run([{ ...gelijk, on: "user-added" }]), [`GET ${basis}`, `PUT ${basis}/a`]);
  });
});
