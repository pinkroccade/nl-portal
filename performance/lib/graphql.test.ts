import { test } from "node:test";
import assert from "node:assert/strict";
import { buildGraphqlRequest, eersteZaakUuid, graphqlErrors } from "./graphql.ts";

test("bouwt een JSON-request met sessiecookie en CSRF-header, zonder Bearer-token", () => {
  const sessie = { cookies: { "__Host-Http-NLP": "s", "__Host-XSRF-TOKEN": "x" } };
  const request = buildGraphqlRequest("{ __typename }", sessie, "debosrand.localhost:3000", { a: 1 });

  assert.deepEqual(JSON.parse(request.body), { query: "{ __typename }", variables: { a: 1 } });
  assert.equal(request.headers["Authorization"], undefined);
  assert.equal(request.headers["Content-Type"], "application/json");
  assert.equal(request.headers["X-XSRF-TOKEN"], "x");
  assert.equal(request.headers["Host"], "debosrand.localhost:3000");
  assert.equal(request.headers["Origin"], "http://debosrand.localhost:3000");
  assert.match(request.headers["Cookie"], /__Host-Http-NLP=s/);
});

test("een geldig antwoord heeft geen fouten", () => {
  assert.deepEqual(graphqlErrors('{"data":{"__typename":"Query"}}'), []);
});

test("GraphQL-fouten bij HTTP 200 tellen als fout", () => {
  assert.deepEqual(graphqlErrors('{"errors":[{"message":"kapot"}],"data":null}'), ["kapot"]);
});

test("een antwoord zonder data of fouten telt als fout", () => {
  assert.equal(graphqlErrors("{}").length, 1);
});

test("een antwoord dat geen JSON is telt als fout", () => {
  assert.equal(graphqlErrors("<html>502</html>").length, 1);
});

test("haalt de uuid van de eerste zaak uit een zakenlijst", () => {
  const antwoord = '{"data":{"getZaken":{"content":[{"uuid":"aaa"},{"uuid":"bbb"}]}}}';
  assert.equal(eersteZaakUuid(antwoord), "aaa");
});

test("een lege zakenlijst of ongeldig antwoord geeft geen zaak-uuid", () => {
  assert.equal(eersteZaakUuid('{"data":{"getZaken":{"content":[]}}}'), undefined);
  assert.equal(eersteZaakUuid("geen json"), undefined);
});

test("een request krijgt een W3C traceparent-header zodat de backend-trace te koppelen is", () => {
  const request = buildGraphqlRequest("{ __typename }", { cookies: {} }, "h:1");
  assert.match(request.headers["traceparent"] ?? "", /^00-[0-9a-f]{32}-[0-9a-f]{16}-01$/);
});

test("elk request krijgt een eigen trace-id", () => {
  const a = buildGraphqlRequest("{ a }", { cookies: {} }, "h:1").headers["traceparent"];
  const b = buildGraphqlRequest("{ a }", { cookies: {} }, "h:1").headers["traceparent"];
  assert.notEqual(a, b);
});
