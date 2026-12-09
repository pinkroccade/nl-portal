// Pure hulpfuncties voor de BFF-login van k6 (ADR 0022): geen k6-imports, zodat `mise run test` ze met node:test toetst.
// De k6-kant (HTTP-verzoeken) staat in auth.ts.

/** Cookies als naam naar waarde; k6 stuurt `Secure`-cookies niet over http, dus de Cookie-header wordt zelf opgebouwd. */
export type Cookies = Record<string, string>;

export const SESSIE_COOKIE = "__Host-Http-NLP";
export const XSRF_COOKIE = "__Host-XSRF-TOKEN";

export interface Sessie {
  cookies: Cookies;
}

/** Start van de authorization-code-flow voor tenant `oin`; bij meer dan één inlogmiddel is `inlogmiddel` verplicht. */
export function startUrl(backend: string, oin: string, inlogmiddel = "gebruikersnaam"): string {
  return `${backend}/oauth2/authorization/${oin}?inlogmiddel=${encodeURIComponent(inlogmiddel)}&returnTo=%2F`;
}

export interface LoginFormulier {
  action: string;
  velden: Record<string, string>;
}

const decodeer = (tekst: string) =>
  tekst.replaceAll("&amp;", "&").replaceAll("&quot;", '"').replaceAll("&#39;", "'").replaceAll("&lt;", "<").replaceAll("&gt;", ">");

const attribuut = (tag: string, naam: string): string | undefined => {
  const treffer = new RegExp(`\\s${naam}\\s*=\\s*(?:"([^"]*)"|'([^']*)')`, "i").exec(tag);
  const waarde = treffer?.[1] ?? treffer?.[2];
  return waarde === undefined ? undefined : decodeer(waarde);
};

/** Leest het eerste `<form>` van de Keycloak-loginpagina: de action en de hidden velden. Null als er geen formulier is. */
export function parseLoginFormulier(html: string): LoginFormulier | null {
  const formulier = /<form\b([^>]*)>([\s\S]*?)<\/form>/i.exec(html);
  if (!formulier) return null;
  const action = attribuut(formulier[1], "action");
  if (!action) return null;
  const velden: Record<string, string> = {};
  for (const input of formulier[2].matchAll(/<input\b[^>]*>/gi)) {
    const naam = attribuut(input[0], "name");
    if (naam && (attribuut(input[0], "type") ?? "text").toLowerCase() === "hidden") {
      velden[naam] = attribuut(input[0], "value") ?? "";
    }
  }
  return { action, velden };
}

/** Maakt een urlencoded body (de browser post het loginformulier zo). */
export function urlencoded(velden: Record<string, string>): string {
  return Object.entries(velden)
    .map(([naam, waarde]) => `${encodeURIComponent(naam)}=${encodeURIComponent(waarde)}`)
    .join("&");
}

/** Zet een absolute redirect naar de publieke tenanthost (bijvoorbeeld `http://debosrand.localhost:3000/login/...`) om naar het backendadres. */
export function naarBackend(locatie: string, publiekeOrigin: string, backend: string): string {
  return locatie.startsWith(publiekeOrigin) ? `${backend}${locatie.slice(publiekeOrigin.length)}` : locatie;
}

export const publiekeOrigin = (host: string) => `http://${host}`;

/** Voegt de cookies uit een antwoord toe aan de pot; een lege waarde (verlopen cookie) haalt hem eruit. */
export function bewaarCookies(pot: Cookies, nieuw: Record<string, { value: string }[]>): void {
  for (const [naam, lijst] of Object.entries(nieuw)) {
    const waarde = lijst.at(-1)?.value;
    if (waarde === undefined || waarde === "") delete pot[naam];
    else pot[naam] = waarde;
  }
}

export const cookieHeader = (pot: Cookies): string =>
  Object.entries(pot)
    .map(([naam, waarde]) => `${naam}=${waarde}`)
    .join("; ");

/** Headers van een ingelogd verzoek: sessiecookie, CSRF (double submit), Origin en de tenanthost. */
export function sessieHeaders(sessie: Sessie, host: string): Record<string, string> {
  const xsrf = sessie.cookies[XSRF_COOKIE];
  return {
    Host: host,
    Origin: publiekeOrigin(host),
    Cookie: cookieHeader(sessie.cookies),
    ...(xsrf ? { "X-XSRF-TOKEN": xsrf } : {}),
  };
}

/** Het inlog-startpunt laat per herkomst-IP 30 starts per minuut toe (ADR 0022); bij grote poelen pauzeren we tussen de logins. */
const MAX_STARTS_PER_MINUUT = 25;

export function pauzeSecondenNaLogin(aantalGebruikers: number): number {
  return aantalGebruikers > MAX_STARTS_PER_MINUUT ? 60 / MAX_STARTS_PER_MINUUT : 0;
}
