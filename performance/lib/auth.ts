import http, { type RefinedResponse, type ResponseType } from "k6/http";
import { check, fail, sleep } from "k6";
import {
  bewaarCookies,
  cookieHeader,
  naarBackend,
  parseLoginFormulier,
  pauzeSecondenNaLogin,
  publiekeOrigin,
  SESSIE_COOKIE,
  startUrl,
  urlencoded,
  XSRF_COOKIE,
  type Cookies,
  type Sessie,
} from "./bff.ts";
import type { PerfConfig } from "./config.ts";

type Antwoord = RefinedResponse<ResponseType | undefined>;

export interface Gebruiker {
  username: string;
  password: string;
}

/** Hoeveel redirects we volgen op zoek naar het Keycloak-loginformulier voordat we opgeven. */
const MAX_REDIRECTS_NAAR_FORMULIER = 5;

/**
 * Een stap van de login moet slagen. Eerst een check, zodat een mislukte stap in `checks` en dus in de smoke-threshold
 * telt (fail() alleen breekt enkel de iteratie af en laat de run groen), daarna fail() om niet door te gaan.
 */
function eis(naam: string, voorwaarde: boolean, melding: string): void {
  check(null, { [naam]: () => voorwaarde });
  if (!voorwaarde) fail(melding);
}

// k6 stuurt Secure-cookies niet over http en de BFF zet alleen Secure-cookies; daarom beheren we de cookies zelf en geven we
// elk verzoek een lege jar mee, zodat de standaard-jar van de VU er niets aan toevoegt.
function verzoek(
  methode: "GET" | "POST",
  url: string,
  naam: string,
  cookies: Cookies,
  extra: { host?: string; body?: string } = {},
): Antwoord {
  const headers: Record<string, string> = { Cookie: cookieHeader(cookies) };
  if (extra.host) headers.Host = extra.host;
  if (extra.body !== undefined) headers["Content-Type"] = "application/x-www-form-urlencoded";
  const antwoord = http.request(methode, url, extra.body ?? null, {
    headers,
    redirects: 0,
    jar: new http.CookieJar(),
    tags: { name: naam },
  });
  bewaarCookies(cookies, antwoord.cookies);
  return antwoord;
}

function redirectDoel(antwoord: Antwoord, vorige: string): string {
  const naar = antwoord.headers.Location ?? antwoord.headers.location;
  eis("login: antwoord bevat een redirect", Boolean(naar), `Login: geen redirect van ${vorige} (HTTP ${antwoord.status})`);
  return naar.startsWith("/") ? `${new URL(vorige).origin}${naar}` : naar;
}

/**
 * Logt in zoals een browser (ADR 0022): de authorization-code-flow via de BFF en het gewone loginformulier van Keycloak.
 * Geeft de sessiecookie en het CSRF-cookie terug, klaar voor GraphQL-verzoeken.
 */
export function inloggen(config: PerfConfig, gebruiker: Gebruiker): Sessie {
  const bff: Cookies = {};
  const keycloak: Cookies = {};

  const start = verzoek("GET", startUrl(config.backendUrl, config.oin), "bff_login_start", bff, { host: config.host });
  eis("login: start geeft een redirect", start.status === 302, `Login: start gaf HTTP ${start.status} (tenanthost ${config.host}, OIN ${config.oin})`);

  // Keycloak toont het formulier, eventueel na een paar redirects.
  let pagina = redirectDoel(start, config.backendUrl);
  let formulier = null;
  for (let stap = 0; stap < MAX_REDIRECTS_NAAR_FORMULIER && !formulier; stap++) {
    const antwoord = verzoek("GET", pagina, "bff_login_pagina", keycloak);
    formulier = antwoord.status === 200 ? parseLoginFormulier(String(antwoord.body)) : null;
    if (!formulier) pagina = redirectDoel(antwoord, pagina);
  }
  eis("login: Keycloak toont een loginformulier", formulier !== null, "Login: de Keycloak-loginpagina bevat geen formulier");

  const verstuurd = verzoek("POST", formulier.action, "bff_login_form", keycloak, {
    body: urlencoded({ ...formulier.velden, username: gebruiker.username, password: gebruiker.password }),
  });
  eis("login: Keycloak accepteert de gebruiker", verstuurd.status === 302, `Login: Keycloak weigerde ${gebruiker.username} (HTTP ${verstuurd.status})`);

  const callbackUrl = naarBackend(redirectDoel(verstuurd, formulier.action), publiekeOrigin(config.host), config.backendUrl);
  const callback = verzoek("GET", callbackUrl, "bff_login_callback", bff, { host: config.host });
  eis("login: de callback geeft een sessiecookie", Boolean(bff[SESSIE_COOKIE]), `Login: geen sessiecookie na de callback voor ${gebruiker.username} (HTTP ${callback.status})`);

  if (!bff[XSRF_COOKIE]) {
    verzoek("GET", `${config.backendUrl}/api/public/sessie`, "bff_sessie", bff, { host: config.host });
  }
  eis("login: de BFF zet een CSRF-cookie", Boolean(bff[XSRF_COOKIE]), "Login: de BFF zette geen CSRF-cookie");
  return { cookies: bff };
}

/** Logt de pool gebruikers eenmalig in (k6 `setup()`) en pauzeert zo nodig tegen de limiet van de inlog-start. */
export function inloggenAlle(config: PerfConfig, gebruikers: Gebruiker[]): Sessie[] {
  const pauze = pauzeSecondenNaLogin(gebruikers.length);
  return gebruikers.map((gebruiker) => {
    const sessie = inloggen(config, gebruiker);
    if (pauze > 0) sleep(pauze);
    return sessie;
  });
}
