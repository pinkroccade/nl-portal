// De lokale DigiD-simulator (#492): een tweede Keycloak-realm (`digid-sim`) in dezelfde Keycloak als de tenantrealms, dat zich als
// DigiD gedraagt (SAML, ondertekende assertion, niveau als `AuthnContextClassRef`, BSN als attribuut `ActingSubjectID` met de
// sectorprefix `s00000000:`). Echte DigiD is lokaal niet bereikbaar (aansluiting en PKIo-certificaat nodig); dev en acceptatie gebruiken
// DigiD-preproductie (zie de deployment-guide). Alleen ontwikkeling: de generator weigert elk ander omgevingstype.
//
// Het template (`keycloak/realm-template/ontwikkeling/digid-sim.json`) heeft de testgebruikers en de loginflows (stapsgewijs opschalen
// naar het gevraagde niveau); de generator voegt per tenantrealm een SAML-client toe en een vastgepind RSA-sleutelpaar. Dat paar
// maakt dev:setup zelf, zodat het certificaat in de koppeling van het tenantrealm (`signingCertificate`) bekend is voordat Keycloak
// start: de koppeling pint het certificaat, zoals bij echte DigiD.
// Het testrealm `keycloak/integratietest/realms/idp-sim-realm.json` is de testvariant met vaste testpoorten; dit is de dev-variant.

import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { nieuweSleutel } from "../../keycloak/integratietest/saml-idp.mjs";
import { DIGID_NIVEAU } from "./realm.mjs";

export const SIM_REALM = "digid-sim";
/** De simulator is een dev-hulpmiddel: het certificaat hoeft niet te verlopen tijdens het leven van een dev-omgeving. */
const GELDIGHEID_MS = 10 * 365 * 86_400_000;
const TEMPLATE = join(dirname(fileURLToPath(import.meta.url)), "..", "..", "keycloak", "realm-template", "ontwikkeling", "digid-sim.json");

const ACTING = "urn:nl-eid-gdi:1.0:ActingSubjectID";
const LEGAL = "urn:nl-eid-gdi:1.0:LegalSubjectID";

/** Een nieuw sleutelpaar voor de simulator: `privateKey` (PKCS#8, base64) en `certificaat` (X.509, base64 van de DER). */
export function maakSimSleutel(maker = nieuweSleutel) {
  const { privateKey, certificaat } = maker("digid-sim", GELDIGHEID_MS);
  return { privateKey: privateKey.export({ type: "pkcs8", format: "der" }).toString("base64"), certificaat };
}

/** De koppelingsgegevens voor het tenantrealm (`idp.digid`): waar de simulator staat en welk certificaat zijn assertions tekent. */
export function simKoppeling({ brokerUrl, sleutel }) {
  return {
    singleSignOnServiceUrl: `${brokerUrl}/realms/${SIM_REALM}/protocol/saml`,
    idpEntityId: `${brokerUrl}/realms/${SIM_REALM}`,
    signingCertificate: sleutel.certificaat,
  };
}

const niveaus = () => JSON.stringify(Object.fromEntries(Object.values(DIGID_NIVEAU).map((urn, i) => [urn, i + 1])));

/** De SAML-client van één tenantrealm: de koppeling `digid` van dat realm is de service provider. */
function samlClient({ brokerUrl, realm }) {
  const entityId = `${brokerUrl}/realms/${realm}`;
  const acs = `${entityId}/broker/digid/endpoint`;
  const attribuutMapper = (name, attribuut, attributeName) => ({
    name,
    protocol: "saml",
    protocolMapper: "saml-user-attribute-mapper",
    config: { "user.attribute": attribuut, "attribute.name": attributeName, "attribute.nameformat": "URI Reference" },
  });
  return {
    clientId: entityId,
    name: `Koppeling digid van realm ${realm}`,
    protocol: "saml",
    enabled: true,
    redirectUris: [acs],
    attributes: {
      "saml.authnstatement": "true",
      "saml.server.signature": "true",
      "saml.assertion.signature": "true",
      "saml.client.signature": "false",
      "saml.signature.algorithm": "RSA_SHA256",
      saml_name_id_format: "persistent",
      saml_force_name_id_format: "true",
      saml_assertion_consumer_url_post: acs,
      "acr.loa.map": niveaus(),
    },
    protocolMappers: [attribuutMapper("acting-subject-id", "acting_subject_id", ACTING), attribuutMapper("legal-subject-id", "legal_subject_id", LEGAL)],
  };
}

/**
 * Het simulatorrealm voor deze tenantrealms.
 * @param {object} p
 * @param {string} p.omgevingstype alleen `ontwikkeling`
 * @param {string} p.brokerUrl de publieke URL van Keycloak (zoals de browser hem ziet)
 * @param {string[]} p.realms de realms (namen) met de koppeling `digid`
 * @param {{privateKey: string, certificaat: string}} p.sleutel zie `maakSimSleutel`
 */
export function genereerDigidSim({ omgevingstype, brokerUrl, realms, sleutel }) {
  if (omgevingstype !== "ontwikkeling") throw new Error("De DigiD-simulator is alleen toegestaan in ontwikkeling");
  if (!Array.isArray(realms) || realms.length === 0) throw new Error("De DigiD-simulator heeft minstens één tenantrealm nodig");
  const realm = JSON.parse(readFileSync(TEMPLATE, "utf8"));
  realm.clients = realms.map((naam) => samlClient({ brokerUrl, realm: naam }));
  realm.components = {
    ...realm.components,
    // Hogere prioriteit dan de sleutel die Keycloak zelf maakt: dit paar tekent de assertions, en het certificaat staat vastgepind in de koppeling.
    "org.keycloak.keys.KeyProvider": [
      {
        name: "digid-sim-rsa",
        providerId: "rsa",
        config: { priority: ["200"], enabled: ["true"], active: ["true"], algorithm: ["RS256"], keyUse: ["SIG"], privateKey: [sleutel.privateKey], certificate: [sleutel.certificaat] },
      },
    ],
  };
  return realm;
}
