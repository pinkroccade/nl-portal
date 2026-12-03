#!/usr/bin/env node
// Realm-baseline (#489): toetst de invarianten uit scripts/lib/realm-baseline.mjs. Draai via `mise run keycloak:realm-baseline`.
// Zonder argumenten: de realms die het template oplevert voor acceptatie en productie (dummy-koppelingen) en voor elke tenant in
// docker-compose/imports/tenants. Exit 1 bij een bevinding, 2 bij een gebruiksfout.
// Een export of fixture:  node scripts/check-realm-baseline.mjs --realm-bestand <realm.json> --omgevingstype <type> --inlogmiddelen digid,yivi
// Een draaiende omgeving: KEYCLOAK_ADMIN_TOKEN=<bearer> node scripts/check-realm-baseline.mjs --url <keycloak> --realm <naam> --tenants <map>
//   (het token is een kortlevend token van een leesaccount; het wordt alleen uit de omgeving gelezen en nooit uitgevoerd)

import { readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { DEV_BROKER_URL, TENANTS_MAP, realmNaam } from "./dev-setup.mjs";
import { maakClientSleutel } from "./lib/clientsleutel.mjs";
import { maakSimSleutel, simKoppeling } from "./lib/digid-sim.mjs";
import { genereerRealm } from "./lib/realm.mjs";
import { realmUitAdminApi, templateProfielen, toetsRealm } from "./lib/realm-baseline.mjs";
import { leesTenantbestanden } from "./lib/tenantbestand.mjs";

const REPO = resolve(dirname(fileURLToPath(import.meta.url)), "..");

function opties(argv) {
  const uit = {};
  for (let i = 0; i < argv.length; i += 2) {
    if (!argv[i].startsWith("--") || argv[i + 1] === undefined) throw new Error(`Onbekend of onvolledig argument ${argv[i]}`);
    uit[argv[i].slice(2)] = argv[i + 1];
  }
  return uit;
}

/** Toetst één tenant: eerst de tenantconfig (ook als de generator het realm weigert), dan het gegenereerde realm. */
function toetsTenant(naam, tenant, sleutel) {
  const bevindingen = toetsRealm(null, tenant);
  try {
    // Een ontwikkeltenant met digid wijst naar de lokale DigiD-simulator (#492), zoals dev:setup het genereert.
    const idp = tenant.omgevingstype === "ontwikkeling" && tenant.inlogmiddelen?.includes("digid") ? { digid: simKoppeling({ brokerUrl: DEV_BROKER_URL, sleutel: maakSimSleutel() }) } : {};
    const realm = genereerRealm({ tenant, realm: realmNaam(tenant.oin), brokerUrl: DEV_BROKER_URL, clientSleutels: [sleutel], idp });
    bevindingen.push(...toetsRealm(realm, tenant));
  } catch (fout) {
    // De generator weigert zelf ook schendingen (bijvoorbeeld gebruikersnaam in productie); de tenantbevinding hierboven noemt die al.
    if (bevindingen.length === 0) bevindingen.push(`het realm is niet te genereren: ${fout.message}`);
  }
  return bevindingen.map((b) => `${naam}: ${b}`);
}

function repoBevindingen(root) {
  const bevindingen = [];
  let aantal = 0;
  for (const p of templateProfielen()) {
    aantal++;
    bevindingen.push(...toetsRealm(p.realm, p.tenant).map((b) => `${p.naam}: ${b}`));
  }
  const sleutel = maakClientSleutel().publiek;
  for (const tenant of leesTenantbestanden(join(root, TENANTS_MAP))) {
    aantal++;
    bevindingen.push(...toetsTenant(`tenant ${tenant.oin}`, tenant, sleutel));
  }
  return { bevindingen, aantal };
}

/** @returns {Promise<number>} exitcode */
export async function draai(argv, { root = REPO, env = process.env, uit = console.log, fout = console.error, haal = fetch } = {}) {
  let bevindingen;
  let aantal = 1;
  try {
    const o = opties(argv);
    if (o["realm-bestand"]) {
      if (!o.omgevingstype) throw new Error("--omgevingstype ontbreekt");
      const tenant = { omgevingstype: o.omgevingstype, inlogmiddelen: (o.inlogmiddelen ?? "").split(",").filter(Boolean) };
      bevindingen = toetsRealm(JSON.parse(readFileSync(o["realm-bestand"], "utf8")), tenant);
    } else if (o.url) {
      if (!o.realm || !o.tenants) throw new Error("--url vraagt ook --realm en --tenants");
      if (!env.KEYCLOAK_ADMIN_TOKEN) throw new Error("KEYCLOAK_ADMIN_TOKEN ontbreekt in de omgeving");
      const tenant = leesTenantbestanden(o.tenants).find((t) => realmNaam(t.oin) === o.realm);
      if (!tenant) throw new Error(`Geen tenantbestand voor realm ${o.realm} in ${o.tenants}`);
      const realm = await realmUitAdminApi({ basisUrl: o.url, realm: o.realm, token: env.KEYCLOAK_ADMIN_TOKEN, haal });
      bevindingen = toetsRealm(realm, tenant);
    } else if (argv.length === 0) {
      ({ bevindingen, aantal } = repoBevindingen(root));
    } else {
      throw new Error("Gebruik: zie de kop van scripts/check-realm-baseline.mjs");
    }
  } catch (e) {
    fout(e.message);
    return 2;
  }
  if (bevindingen.length > 0) {
    fout(`Realm-baseline geschonden (${bevindingen.length}):\n${bevindingen.map((b) => `  - ${b}`).join("\n")}`);
    return 1;
  }
  uit(`Realm-baseline: ${aantal} realm(s) voldoen aan alle invarianten.`);
  return 0;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) process.exitCode = await draai(process.argv.slice(2));
