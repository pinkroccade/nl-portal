/*
 * Copyright 2026 PinkRoccade Local Government B.V.
 *
 * Licensed under EUPL, Version 1.2 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/**
 * De frontend werkt met de sessie van de backend (BFF, ADR 0022): de browser heeft alleen een sessiecookie en nooit een token.
 * Alles hier is same-origin; muterende aanroepen sturen het CSRF-token uit het cookie mee in een header.
 */

/** Het sessie-endpoint van de backend: zegt of de burger is ingelogd, zonder tokens of BSN. */
export const SESSIE_PAD = "/api/public/sessie";
/** Meldt aan de backend dat de burger actief is geweest (`POST`, 204); alleen voor een ingelogde sessie. */
export const ACTIVITEIT_PAD = "/api/sessie/activiteit";
/**
 * Header voor een aanroep die de SPA uit zichzelf doet (zoals een poll), niet door een handeling van de burger. De backend telt
 * zo'n aanroep niet als activiteit, zodat hij de sessie niet openhoudt.
 */
export const ACHTERGROND_HEADER = "X-NLP-Achtergrond";
export const UITLOG_PAD = "/logout";
export const CSRF_COOKIE = "__Host-XSRF-TOKEN";
export const CSRF_HEADER = "X-XSRF-TOKEN";
export const CSRF_PARAMETER = "_csrf";

export type SessieStatus = {
  ingelogd: boolean;
  /** `burger` of `bedrijf`. */
  vertegenwoordigde?: "burger" | "bedrijf";
  namensEenAnder?: boolean;
  inlogmiddel?: string;
  /** Absoluut einde van de sessie (ISO-8601). */
  verlooptOp?: string;
  /** Na zoveel seconden zonder activiteit verloopt de sessie; de backend is hierin leidend, de frontend waarschuwt alleen. */
  inactiviteitSeconden?: number;
  /** Alleen als er niet is ingelogd: het pad om in te loggen en de ingeschakelde inlogmiddelen. */
  loginPad?: string;
  inlogmiddelen?: string[];
};

/** Het CSRF-token uit het cookie, of `undefined` zolang de backend het nog niet heeft gezet. */
export const csrfToken = (
  cookies: string = document.cookie,
): string | undefined => {
  const gevonden = cookies
    .split(";")
    .map((deel) => deel.trim())
    .find((deel) => deel.startsWith(`${CSRF_COOKIE}=`));
  return gevonden
    ? decodeURIComponent(gevonden.substring(CSRF_COOKIE.length + 1))
    : undefined;
};

/**
 * De HTTP-statussen die de sessiestatus laten controleren: 401, en de 403 van de origin-/CSRF-controle van de BFF (zonder body).
 * De sessie is pas verlopen als die controle een anonieme status geeft. Een 403 `GEEN_TOEGANG` is dat niet: zie [isGeenToegangAntwoord].
 */
export const SESSIE_VERLOPEN_STATUSSEN: readonly number[] = [401, 403];

/**
 * Of dit een 403 is waarmee de eigen backend een object weigert (problem+json met `code: GEEN_TOEGANG`, ADR 0031): de inwoner is
 * ingelogd maar mag dit niet zien. Leest een kloon, zodat de aanroeper de body nog kan lezen.
 */
export const isGeenToegangAntwoord = async (
  response: Response,
): Promise<boolean> => {
  if (response.status !== 403) return false;
  try {
    const body: unknown = await response.clone().json();
    return (
      typeof body === "object" &&
      body !== null &&
      (body as { code?: unknown }).code === "GEEN_TOEGANG"
    );
  } catch {
    return false;
  }
};

/** Of de URL (relatief of absoluut) bij dezelfde origin als `locatie` hoort; een onleesbare URL telt als andere origin. */
export const isZelfdeOrigin = (
  url: string | URL,
  locatie: Pick<Location, "href" | "origin"> = window.location,
): boolean => {
  try {
    return new URL(url, locatie.href).origin === locatie.origin;
  } catch {
    return false;
  }
};

const VEILIGE_METHODEN = ["GET", "HEAD", "OPTIONS"];

/** Het doel van een aanroep: de URL (relatief of absoluut) en de methode (standaard `GET`). */
export type CsrfDoel = { url: string | URL; method?: string };

/**
 * De header voor een muterende aanroep naar dezelfde origin (double submit); leeg zolang er geen token is, bij `GET`/`HEAD`/`OPTIONS`
 * en bij een andere origin, zodat het token nooit naar een andere partij lekt.
 */
export const csrfHeaders = (
  { url, method = "GET" }: CsrfDoel,
  cookies?: string,
  locatie: Pick<Location, "href" | "origin"> = window.location,
): Record<string, string> => {
  if (VEILIGE_METHODEN.includes(method.toUpperCase())) return {};
  if (!isZelfdeOrigin(url, locatie)) return {};
  const token = csrfToken(cookies);
  return token ? { [CSRF_HEADER]: token } : {};
};

export class SessieOphalenMislukt extends Error {}

/** Haalt de sessiestatus op. Het antwoord wordt nooit gecachet; een andere uitkomst dan 200 is een fout. */
export const haalSessie = async (
  haal: typeof fetch = fetch,
  pad: string = SESSIE_PAD,
): Promise<SessieStatus> => {
  const response = await haal(pad, {
    credentials: "same-origin",
    cache: "no-store",
    headers: { Accept: "application/json" },
  });
  if (!response.ok)
    throw new SessieOphalenMislukt(`Sessie ophalen gaf ${response.status}`);
  return (await response.json()) as SessieStatus;
};

/** Een pad binnen het portaal waar na het inloggen naartoe wordt teruggekeerd; alles anders valt weg. */
export const veiligReturnPad = (pad: string): string | undefined =>
  /^\/(?!\/)[A-Za-z0-9/_.~%=&?-]*$/.test(pad) ? pad : undefined;

/** De URL om in te loggen met een inlogmiddel; de backend controleert het middel en het return-pad opnieuw. */
export const loginUrl = (
  loginPad: string,
  inlogmiddel: string,
  returnTo?: string,
): string => {
  const parameters = new URLSearchParams({ inlogmiddel });
  const veilig = returnTo ? veiligReturnPad(returnTo) : undefined;
  if (veilig && veilig !== "/") parameters.set("returnTo", veilig);
  return `${loginPad}?${parameters.toString()}`;
};

/**
 * Uitloggen is alleen een `POST` met CSRF-token. Een formulier (geen `fetch`), want het antwoord is een redirect naar de
 * Keycloak-sessie die ook moet eindigen en die een `fetch` niet kan volgen.
 */
export const logoutViaFormulier = (doc: Document = document): void => {
  const formulier = doc.createElement("form");
  formulier.method = "post";
  formulier.action = UITLOG_PAD;
  const token = csrfToken(doc.cookie);
  if (token) {
    const veld = doc.createElement("input");
    veld.type = "hidden";
    veld.name = CSRF_PARAMETER;
    veld.value = token;
    formulier.appendChild(veld);
  }
  doc.body.appendChild(formulier);
  formulier.submit();
};

/** De publieke route van de inlogpagina. */
export const INLOG_ROUTE = "/inloggen";

const isInlogRoute = (pad: string) =>
  pad === INLOG_ROUTE ||
  pad.startsWith(`${INLOG_ROUTE}/`) ||
  pad.startsWith(`${INLOG_ROUTE}?`);

export type Locatie = Pick<Location, "pathname" | "search">;

/**
 * Het pad waar na het inloggen naartoe wordt teruggekeerd: op de inlogpagina de parameter `returnTo`, elders de huidige pagina.
 * Alleen een relatief pad binnen het portaal (dezelfde regel als de backend) en nooit de inlogpagina zelf.
 */
export const terugkeerPad = ({
  pathname,
  search,
}: Locatie): string | undefined => {
  const pad = isInlogRoute(pathname)
    ? (new URLSearchParams(search).get("returnTo") ?? "")
    : pathname + search;
  const veilig = veiligReturnPad(pad);
  return veilig && !isInlogRoute(veilig) ? veilig : undefined;
};

/**
 * De URL van de inlogpagina voor een anonieme bezoeker van `locatie`: met de deeplink als `returnTo`. Een foutaanduiding van de
 * backend op de beginpagina (`?inloggen=mislukt`, `?error=...`) gaat mee als vaste waarde, nooit als vrije tekst.
 */
export const inlogRouteUrl = (locatie: Locatie): string => {
  const parameters = new URLSearchParams();
  const doel = terugkeerPad(locatie);
  if (doel && doel !== "/") parameters.set("returnTo", doel);
  const melding = inlogMelding(locatie.search);
  if (melding === "geannuleerd") parameters.set("error", "access_denied");
  else if (melding === "mislukt") parameters.set("inloggen", "mislukt");
  const query = parameters.toString();
  return query ? `${INLOG_ROUTE}?${query}` : INLOG_ROUTE;
};

/** De melding die de querystring vraagt: `access_denied` is annuleren (T3), elke andere fout is een mislukte login. */
export const inlogMelding = (
  search: string,
): "geannuleerd" | "mislukt" | undefined => {
  const parameters = new URLSearchParams(search);
  const fout = parameters.get("error");
  if (fout === "access_denied") return "geannuleerd";
  if (fout !== null || parameters.get("inloggen") === "mislukt")
    return "mislukt";
  return undefined;
};
