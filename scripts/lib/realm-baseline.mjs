// Policy-as-code-check op een Keycloak-realm (#489): de invarianten die de realmafdwinging van de BFF (#499) bewaken, zodat ze niet
// ongemerkt eroderen. Dezelfde toets draait op het realm dat de generator uit het template maakt (CI) en op een realm dat uit de
// admin-API van een draaiende omgeving wordt opgebouwd (periodiek). Zonder externe dependencies, zoals de andere scripts in deze map.
import { maakClientSleutel } from "./clientsleutel.mjs";
import { genereerRealm } from "./realm.mjs";

/** Inlogmiddelen die als identity provider in het realm staan; `gebruikersnaam` is een lokale login zonder koppeling. */
const MET_KOPPELING = ["digid", "yivi"];
/** De enige authenticator in de directGrantFlow: weigert elke direct grant (ROPC) in het realm (#488). */
const DIRECT_GRANT_WEIGERAAR = "deny-access-authenticator";
const WACHTWOORD_AUTHENTICATORS = new Set(["auth-username-password-form", "auth-password-form", "idp-username-password-form", "reset-credentials-choose-user"]);
const MAX_SSO_IDLE_DIGID = 15 * 60;

/** Single logout met Open Formulieren (#495, DigiD Eenmalig inloggen): de client moet vertrouwelijk zijn, PKCE eisen en de sessie via back-channel logout kunnen beëindigen. */
function toetsOpenFormulieren(client, bevindingen) {
  const naam = `client ${client.clientId}`;
  const a = client.attributes ?? {};
  if (client.publicClient !== false) bevindingen.push(`${naam}: moet een vertrouwelijke client zijn (publicClient false)`);
  if (client.standardFlowEnabled !== true) bevindingen.push(`${naam}: de authorization code flow moet aan staan`);
  if (client.implicitFlowEnabled !== false) bevindingen.push(`${naam}: implicitFlowEnabled moet false zijn`);
  if (a["pkce.code.challenge.method"] !== "S256") bevindingen.push(`${naam}: PKCE S256 is verplicht`);
  if (!/^https?:\/\/[^*]+$/.test(a["backchannel.logout.url"] ?? "")) bevindingen.push(`${naam}: backchannel.logout.url ontbreekt of is ongeldig; zonder single logout blijft de sessie in Open Formulieren staan`);
  if (a["backchannel.logout.session.required"] !== "true") bevindingen.push(`${naam}: backchannel.logout.session.required moet true zijn`);
  const uris = client.redirectUris ?? [];
  if (uris.length === 0 || uris.some((u) => u.includes("*"))) bevindingen.push(`${naam}: redirectUris moeten exact zijn (geen wildcard) en mogen niet leeg zijn`);
}

const flowIndex = (realm) => new Map((realm.authenticationFlows ?? []).map((f) => [f.alias, f]));

/** Alle authenticators in een flow, subflows meegerekend; een onbekende subflow wordt overgeslagen (een admin-API-lijst is al plat). */
function authenticatorsIn(alias, flows, bezocht = new Set()) {
  const flow = flows.get(alias);
  if (!flow || bezocht.has(alias)) return [];
  bezocht.add(alias);
  return (flow.authenticationExecutions ?? []).flatMap((e) => (e.flowAlias ? authenticatorsIn(e.flowAlias, flows, bezocht) : e.authenticator ? [e.authenticator] : []));
}

function toetsFlow(rol, alias, flows, bevindingen) {
  if (!alias || !flows.has(alias)) {
    bevindingen.push(`${rol}: flow ${JSON.stringify(alias ?? "(standaard)")} staat niet in het realm; een ingebouwde flow bevat een wachtwoordauthenticator`);
    return;
  }
  for (const a of authenticatorsIn(alias, flows)) {
    if (WACHTWOORD_AUTHENTICATORS.has(a)) bevindingen.push(`${rol}: flow ${alias} bevat de wachtwoordauthenticator ${a}`);
  }
}

/** De directGrantFlow moet een eigen flow zijn die alles weigert; de ingebouwde `direct grant` laat gebruikersnaam en wachtwoord toe. */
function toetsDirectGrantFlow(realm, flows, bevindingen) {
  const alias = realm.directGrantFlow;
  if (!alias || !flows.has(alias)) {
    bevindingen.push(`directGrantFlow: flow ${JSON.stringify(alias ?? "(standaard)")} staat niet in het realm; de ingebouwde direct grant flow laat ROPC met een wachtwoord toe`);
    return;
  }
  const authenticators = authenticatorsIn(alias, flows);
  if (authenticators.length !== 1 || authenticators[0] !== DIRECT_GRANT_WEIGERAAR) {
    bevindingen.push(`directGrantFlow: flow ${alias} moet alleen ${DIRECT_GRANT_WEIGERAAR} bevatten, nu [${authenticators.join(", ")}]`);
  }
}

/**
 * Toetst een realm aan de baseline. `realm` mag `null` zijn (dan alleen de tenantconfig).
 * Ontwikkeling krijgt alleen de universele invarianten: demo-gebruikers en de wachtwoordflow horen daar bij het testinlogmiddel.
 * Het testinlogmiddel `gebruikersnaam` mag buiten productie de browserflow met wachtwoordformulier houden; lokale gebruikers met credentials blijven verboden.
 * @param {object|null} realm export in de vorm van keycloak-config-cli (zie `realmUitAdminApi` voor een draaiende omgeving)
 * @param {{omgevingstype: string, inlogmiddelen: string[]}} tenant de samengevoegde tenantconfig
 * @returns {string[]} de bevindingen; leeg als het realm voldoet
 */
export function toetsRealm(realm, tenant) {
  const bevindingen = [];
  const productie = tenant.omgevingstype === "productie";
  const strikt = tenant.omgevingstype !== "ontwikkeling";
  const middelen = tenant.inlogmiddelen ?? [];
  if (productie && middelen.includes("gebruikersnaam")) bevindingen.push("tenant: gebruikersnaam staat in de inlogmiddelen van een productietenant");
  if (!realm) return bevindingen;

  if (realm.registrationAllowed !== false) bevindingen.push("realm: registrationAllowed moet false zijn");

  for (const client of realm.clients ?? []) {
    if (/perf/i.test(client.clientId ?? "")) bevindingen.push(`client ${client.clientId}: een perf-client hoort niet in dit realm`);
    // Ook de ingebouwde clients (admin-cli heeft standaard directe grants aan) en uitgeschakelde clients: een ROPC-pad mag nergens openstaan.
    if (client.directAccessGrantsEnabled !== false) bevindingen.push(`client ${client.clientId}: directAccessGrantsEnabled moet false zijn`);
    if (client.enabled === false) continue;
    if (client.clientId === "open-formulieren") toetsOpenFormulieren(client, bevindingen);
  }

  toetsDirectGrantFlow(realm, flowIndex(realm), bevindingen);

  const aliassen = (realm.identityProviders ?? []).map((i) => i.alias).sort();
  const verwacht = middelen.filter((m) => MET_KOPPELING.includes(m)).sort();
  if (JSON.stringify(aliassen) !== JSON.stringify(verwacht)) {
    bevindingen.push(`identityProviders: [${aliassen.join(", ")}] wijkt af van de inlogmiddelen met een koppeling uit de tenantconfig [${verwacht.join(", ")}]`);
  }

  if (aliassen.includes("digid") || middelen.includes("digid")) {
    const idle = realm.ssoSessionIdleTimeout;
    if (typeof idle !== "number" || idle > MAX_SSO_IDLE_DIGID) bevindingen.push(`realm: ssoSessionIdleTimeout (${idle}) moet bij DigiD ten hoogste ${MAX_SSO_IDLE_DIGID} seconden zijn`);
  }

  if (strikt) {
    for (const u of realm.users ?? []) {
      if ((u.credentials ?? []).length > 0) bevindingen.push(`user ${u.username}: een lokale gebruiker met credentials hoort niet in dit realm`);
    }
    const flows = flowIndex(realm);
    // Het testinlogmiddel is een wachtwoordlogin: de ingebouwde browserflow is daar bedoeld.
    if (!middelen.includes("gebruikersnaam")) toetsFlow("browserFlow", realm.browserFlow, flows, bevindingen);
    for (const idp of realm.identityProviders ?? []) toetsFlow(`firstBrokerLoginFlow van ${idp.alias}`, idp.firstBrokerLoginFlowAlias, flows, bevindingen);
  }
  return bevindingen;
}

const JSON_KOP = { Accept: "application/json" };

/**
 * Bouwt uit de admin-API van een draaiende Keycloak een realm in de vorm van een export (alleen wat `toetsRealm` leest).
 * Het token is een kortlevend bearer-token van een serviceaccount met alleen leesrechten (view-realm, view-clients, view-users).
 * @param {{basisUrl: string, realm: string, token: string, haal?: typeof fetch}} p
 */
export async function realmUitAdminApi({ basisUrl, realm, token, haal = fetch }) {
  const basis = `${basisUrl.replace(/\/$/, "")}/admin/realms/${encodeURIComponent(realm)}`;
  const opties = { headers: { ...JSON_KOP, Authorization: `Bearer ${token}` } };
  const lees = async (pad) => {
    const r = await haal(`${basis}${pad}`, opties);
    if (!r.ok) throw new Error(`Admin-API ${pad || "/"} antwoordde ${r.status}`);
    return r.json();
  };

  const rep = await lees("");
  const clients = await lees("/clients?max=1000");
  const identityProviders = await lees("/identity-provider/instances");
  const flowLijst = await lees("/authentication/flows");
  const authenticationFlows = [];
  for (const f of flowLijst) {
    const uitvoeringen = await lees(`/authentication/flows/${encodeURIComponent(f.alias)}/executions`);
    authenticationFlows.push({
      alias: f.alias,
      authenticationExecutions: uitvoeringen.filter((e) => !e.authenticationFlow).map((e) => ({ authenticator: e.providerId, requirement: e.requirement })),
    });
  }
  const users = [];
  for (let eerste = 0; ; eerste += 100) {
    const pagina = await lees(`/users?first=${eerste}&max=100`);
    const metCredentials = await Promise.all(pagina.map(async (u) => ({ username: u.username, credentials: await lees(`/users/${encodeURIComponent(u.id)}/credentials`) })));
    users.push(...metCredentials);
    if (pagina.length < 100) break;
  }
  return { ...rep, clients, identityProviders, authenticationFlows, users };
}

const PROFIEL_BASIS = { oin: "00000099000000000009", naam: "Template-profiel", domeinen: ["mijn.profiel.example"], thema: { titel: "Profiel" } };
const PROFIEL_IDP = {
  digid: { authorizationUrl: "https://signicat.example/auth", tokenUrl: "https://signicat.example/token", jwksUrl: "https://signicat.example/jwks", issuer: "https://signicat.example", clientId: "nl-portal-digid" },
  yivi: { authorizationUrl: "https://wallet.example/auth", tokenUrl: "https://wallet.example/token", jwksUrl: "https://wallet.example/jwks", issuer: "https://wallet.example", clientId: "nl-portal" },
};

/**
 * De realms die het template voor acceptatie en productie oplevert met dummy-koppelingsgegevens: de repo bevat alleen
 * ontwikkeltenants, dus zonder deze profielen toetst CI nooit de strikte invarianten op het template zelf.
 */
export function templateProfielen() {
  const sleutel = maakClientSleutel().publiek;
  const tenants = [
    { naam: "template-productie-met-open-formulieren", tenant: { ...PROFIEL_BASIS, omgevingstype: "productie", inlogmiddelen: ["digid"], minimumNiveau: "substantieel" }, openFormulieren: { domeinen: ["formulieren.profiel.example"] } },
    { naam: "template-productie", tenant: { ...PROFIEL_BASIS, omgevingstype: "productie", inlogmiddelen: ["digid"], minimumNiveau: "substantieel" } },
    { naam: "template-productie-met-wallet", tenant: { ...PROFIEL_BASIS, omgevingstype: "productie", inlogmiddelen: ["digid", "yivi"], minimumNiveau: "substantieel" } },
    { naam: "template-acceptatie", tenant: { ...PROFIEL_BASIS, omgevingstype: "acceptatie", inlogmiddelen: ["digid", "yivi"], minimumNiveau: "midden" } },
  ];
  return tenants.map(({ naam, tenant, openFormulieren }) => ({
    naam,
    tenant,
    realm: genereerRealm({ tenant, realm: "profiel", brokerUrl: "https://login.example", clientSleutels: [sleutel], idp: PROFIEL_IDP, openFormulieren }),
  }));
}
