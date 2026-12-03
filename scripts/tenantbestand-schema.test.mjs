// De tenantbestanden die dev:setup genereert (host-variant, verid-variant) blijven geldig tegen backend/schema/tenant.schema.json:
// de backend (TenantFileLoader) weigert onbekende eigenschappen, dus een script mag er geen toevoegen (#797).
import { test } from "node:test";
import assert from "node:assert/strict";
import { cpSync, mkdtempSync, readFileSync, readdirSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { TENANTS_MAP, genereerHostTenants, genereerVeridTenants } from "./dev-setup.mjs";
import { parseTenantYaml } from "./lib/tenantbestand.mjs";

const repo = resolve(import.meta.dirname, "..");
const schema = JSON.parse(readFileSync(join(repo, "backend/schema/tenant.schema.json"), "utf8"));

/** Alle eigenschappen die het schema niet kent waar `additionalProperties: false` staat, als paden. */
function onbekend(waarde, sch, pad = "") {
  if (!waarde || typeof waarde !== "object" || !sch) return [];
  if (Array.isArray(waarde)) return waarde.flatMap((w, i) => onbekend(w, sch.items, `${pad}[${i}]`));
  return Object.entries(waarde).flatMap(([k, v]) => {
    const sub = sch.properties?.[k];
    if (!sub) return sch.additionalProperties === false ? [`${pad}${k}`] : [];
    return onbekend(v, sub, `${pad}${k}.`);
  });
}

test("de tenantbestanden in de repo en de door dev:setup gegenereerde varianten bevatten alleen eigenschappen uit het schema", () => {
  const root = mkdtempSync(join(tmpdir(), "tenants-schema-"));
  try {
    cpSync(join(repo, TENANTS_MAP), join(root, TENANTS_MAP), { recursive: true });
    const paden = [...readdirSync(join(root, TENANTS_MAP)).map((n) => join(root, TENANTS_MAP, n)), ...genereerHostTenants(root).map((p) => join(root, p)), ...genereerVeridTenants(root).map((p) => join(root, p))];
    assert.ok(paden.length >= 6);
    for (const pad of paden.filter((p) => p.endsWith(".yaml"))) assert.deepEqual(onbekend(parseTenantYaml(readFileSync(pad, "utf8")), schema), [], pad);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test("de controle vangt een eigenschap die het schema niet kent", () => {
  assert.deepEqual(onbekend({ oin: "1", accountBewaartermijn: "PT24H" }, schema), ["accountBewaartermijn"]);
});
