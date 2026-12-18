// De lokale DigiD-simulator (#492): een tweede Keycloak-realm (`digid-sim`) in dezelfde Keycloak als de tenantrealms, dat zich gedraagt als
// DigiD via de broker Signicat (OIDC, ADR 0034): ID-token met `acr` (niveau), `nin` (het BSN) en `nin_type` (`BSN`). Echte DigiD is
// lokaal niet bereikbaar (aansluiting nodig); dev en acceptatie gebruiken een Signicat-testomgeving. Alleen ontwikkeling: de generator
// weigert elk ander omgevingstype.
//
// Het template (`keycloak/realm-template/ontwikkeling/digid-sim.json`) heeft de testgebruikers en de loginflows (stapsgewijs opschalen
// naar het gevraagde niveau); de generator voegt per tenantrealm een OIDC-client toe. Het clientgeheim maakt dev:setup willekeurig en deelt het
// met de koppeling van het tenantrealm via `KEYCLOAK_DIGID_CLIENT_SECRET` (kcc-substitutie).
// Het testrealm `keycloak/integratietest/realms/idp-sim-realm.json` is de testvariant met vaste testpoorten; dit is de dev-variant.

import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { DIGID_NIVEAU } from "./realm.mjs";

export const SIM_REALM = "digid-sim";
const TEMPLATE = join(dirname(fileURLToPath(import.meta.url)), "..", "..", "keycloak", "realm-template", "ontwikkeling", "digid-sim.json");

/** De clientId van de koppeling `digid` van een tenantrealm in de simulator. */
export const simClientId = (realm) => `digid-${realm}`;

/** De koppelingsgegevens voor het tenantrealm (`idp.digid`): waar de simulator staat en met welke client het tenantrealm zich meldt. */
export function simKoppeling({ brokerUrl, realm }) {
  const basis = `${brokerUrl}/realms/${SIM_REALM}`;
  return {
    authorizationUrl: `${basis}/protocol/openid-connect/auth`,
    tokenUrl: `${basis}/protocol/openid-connect/token`,
    jwksUrl: `${basis}/protocol/openid-connect/certs`,
    issuer: basis,
    clientId: simClientId(realm),
    scope: "openid",
  };
}

const niveaus = () => JSON.stringify(Object.fromEntries(Object.values(DIGID_NIVEAU).map((acr, i) => [acr, i + 1])));

/** De OIDC-client van één tenantrealm: de koppeling `digid` van dat realm is de relying party. */
function oidcClient({ brokerUrl, realm, clientSecret }) {
  const hardcoded = (name, claim, value) => ({
    name,
    protocol: "openid-connect",
    protocolMapper: "oidc-hardcoded-claim-mapper",
    config: { "claim.name": claim, "claim.value": value, "jsonType.label": "String", "id.token.claim": "true", "access.token.claim": "false", "userinfo.token.claim": "false" },
  });
  return {
    clientId: simClientId(realm),
    name: `Koppeling digid van realm ${realm}`,
    protocol: "openid-connect",
    enabled: true,
    publicClient: false,
    secret: clientSecret,
    standardFlowEnabled: true,
    directAccessGrantsEnabled: false,
    redirectUris: [`${brokerUrl}/realms/${realm}/broker/digid/endpoint`],
    attributes: {
      "pkce.code.challenge.method": "S256",
      "acr.loa.map": niveaus(),
      // Zonder `acr_values` van de BFF (die het minimum van de tenant meestuurt, `forwardParameters`) levert de simulator Basis: één inlogstap.
      "default.acr.values": DIGID_NIVEAU.basis,
    },
    defaultClientScopes: ["web-origins", "acr", "roles"],
    protocolMappers: [
      {
        name: "nin",
        protocol: "openid-connect",
        protocolMapper: "oidc-usermodel-attribute-mapper",
        config: { "user.attribute": "nin", "claim.name": "nin", "jsonType.label": "String", "id.token.claim": "true", "access.token.claim": "false", "userinfo.token.claim": "false" },
      },
      hardcoded("nin-type", "nin_type", "BSN"),
    ],
  };
}

/**
 * Het simulatorrealm voor deze tenantrealms.
 * @param {object} p
 * @param {string} p.omgevingstype alleen `ontwikkeling`
 * @param {string} p.brokerUrl de publieke URL van Keycloak (zoals de browser hem ziet)
 * @param {string[]} p.realms de realms (namen) met de koppeling `digid`
 * @param {string} p.clientSecret het gedeelde clientgeheim (`KEYCLOAK_DIGID_CLIENT_SECRET`)
 */
export function genereerDigidSim({ omgevingstype, brokerUrl, realms, clientSecret }) {
  if (omgevingstype !== "ontwikkeling") throw new Error("De DigiD-simulator is alleen toegestaan in ontwikkeling");
  if (!Array.isArray(realms) || realms.length === 0) throw new Error("De DigiD-simulator heeft minstens één tenantrealm nodig");
  if (typeof clientSecret !== "string" || clientSecret === "") throw new Error("De DigiD-simulator heeft een clientgeheim nodig");
  const realm = JSON.parse(readFileSync(TEMPLATE, "utf8"));
  realm.clients = realms.map((naam) => oidcClient({ brokerUrl, realm: naam, clientSecret }));
  return realm;
}
