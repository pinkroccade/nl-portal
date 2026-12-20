/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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
import { ACHTERGROND_HEADER } from "@nl-portal/nl-portal-authentication";
import type { FooterLinks } from "./footer";

/** De gezondheid van een module; een onbekende waarde van de backend geldt als `unknown`. */
export type ModuleStatus = "up" | "degraded" | "unknown";

/** Of een module voor de tenant aan staat en hoe gezond hij is (`modules` in `GET /api/public/frontend`). */
export interface FrontendModule {
  enabled: boolean;
  /** Ontbreekt bij een backend die nog geen modulestatus levert. */
  status?: ModuleStatus;
}

/** De toestand van een module voor de frontend: uit, aan, of aan maar verstoord. */
export interface ModuleToestand {
  enabled: boolean;
  degraded: boolean;
  status: ModuleStatus;
}

/** Leest een module uit de configuratie; een module die ontbreekt geldt als uit (fail-closed). */
export const moduleToestand = (
  features: Features | undefined,
  naam: string,
): ModuleToestand => {
  const module = features?.modules?.[naam];
  const enabled = module?.enabled === true;
  const status: ModuleStatus = !enabled
    ? "unknown"
    : module?.status === "degraded"
      ? "degraded"
      : "up";

  return { enabled, degraded: status === "degraded", status };
};

export interface Features {
  theme: {
    /** Titel van het portaal voor deze tenant; ontbreekt bij een tenant zonder thematitel. */
    title?: string;
    logo: string;
    /** Favicon van de tenant (data-URI of tenant-asset-URL); ontbreekt bij een tenant zonder favicon, dan geldt die uit index.html. */
    favicon?: string;
    style: string;
    /** De footerlinks van de tenant; een niet ingestelde link ontbreekt en zonder links ontbreekt het blok. */
    footer?: FooterLinks;
  };
  properties: {
    messageCountPollingInterval: number;
    myAddressChangeUrl: string;
    myAddressResearchMoreInfoUrl: string;
    myAddressResearchUrl: string;
    myBrpChangeUrl: string;
    myBrpConfidentiallyChangeUrl: string;
    myGenderChangeUrl: string;
    myNameChangeUrl: string;
    overviewCurrentCasesPreviewLength: number;
    overviewMaintenanceAlertTextEn: string;
    overviewMaintenanceAlertTextNl: string;
    overviewMaintenanceAlertTitleEn: string;
    overviewMaintenanceAlertTitleNl: string;
    themeClass: string;
  };
  /** Ontbreekt een module in de lijst, dan geldt hij als uit (fail-closed). */
  modules?: Record<string, FrontendModule>;
  toggles: {
    casesContactMomentsEnabled: boolean;
    casesPartialSearchEnabled: boolean;
    casesResultExplanationEnabled: boolean;
    messageCountEnabled: boolean;
    myInhabitantCountEnabled: boolean;
    openProductEnabled: boolean;
    overviewIntroEnabled: boolean;
    overviewMaintenanceAlertEnabled: boolean;
  };
}

/**
 * De frontendconfiguratie is een enkelvoudig faalpunt: zonder deze respons toont
 * het portaal niets. Daarom een time-out per poging en een paar herpogingen met
 * oplopende wachttijd, zodat een korte netwerkhapering of een backend die net
 * opstart vanzelf overgaat. Blijft het mis, dan gooit de helper en toont de
 * aanroeper een foutscherm met een herhaalmogelijkheid -- geen eeuwig skelet.
 */
export interface FrontendConfigOpties {
  /** Time-out per poging in milliseconden. */
  timeoutMs?: number;
  /** Totaal aantal pogingen, inclusief de eerste. */
  pogingen?: number;
  /** Wachttijd voor de eerste herpoging; verdubbelt daarna per poging. */
  wachttijdMs?: number;
}

const STANDAARD_TIMEOUT_MS = 5_000;
const STANDAARD_POGINGEN = 3;
const STANDAARD_WACHTTIJD_MS = 500;

/**
 * Een fout waar een herpoging niets aan verandert: de backend heeft geantwoord,
 * maar met een status of een lichaam dat bij een volgende poging hetzelfde is.
 * Alleen bij netwerkfouten, time-outs en 5xx heeft opnieuw proberen zin -- anders
 * staat de gebruiker nodeloos lang naar een skelet te kijken.
 */
class DefinitieveConfigFout extends Error {}

const wacht = (ms: number) =>
  new Promise((resolve) => {
    setTimeout(resolve, ms);
  });

/** Een geladen configuratie met de `ETag` waarmee hij is opgehaald. */
export interface GeladenConfig {
  features: Features;
  etag: string | null;
}

const haalConfigOp = async (
  restUri: string,
  timeoutMs: number,
  etag: string | null = null,
  achtergrond = false,
): Promise<GeladenConfig | null> => {
  const afbreker = new AbortController();
  const timer = setTimeout(() => {
    afbreker.abort(
      new Error(`Frontend config request timed out (${timeoutMs}ms)`),
    );
  }, timeoutMs);

  try {
    // eslint-disable-next-line no-restricted-syntax -- benoemde uitzondering op de browserplatform-poort: anonieme GET op /public/frontend. Deze ophaling voedt ApiProvider en kan er dus niet doorheen; ze wijzigt niets, dus een CSRF-token heeft hier geen functie.
    const response = await fetch(`${restUri}/public/frontend`, {
      credentials: "same-origin",
      signal: afbreker.signal,
      headers: {
        ...(etag ? { "If-None-Match": etag } : {}),
        // Een verversing doet de SPA uit zichzelf (terugkeer naar het tabblad): geen activiteit van de burger.
        ...(achtergrond ? { [ACHTERGROND_HEADER]: "1" } : {}),
      },
    });

    if (response.status === 304) return null;

    if (!response.ok) {
      const melding = `Frontend config request failed: ${response.status}`;

      throw response.status >= 500
        ? new Error(melding)
        : new DefinitieveConfigFout(melding);
    }

    try {
      return {
        features: (await response.json()) as Features,
        etag: response.headers?.get("ETag") ?? null,
      };
    } catch (fout) {
      throw new DefinitieveConfigFout(
        `Frontend config response could not be parsed: ${String(fout)}`,
      );
    }
  } finally {
    clearTimeout(timer);
  }
};

/**
 * Eén poging om de configuratie te verversen met `If-None-Match`: `null` bij een 304 (ongewijzigd, de state blijft zoals hij
 * is). Een fout gooit; de aanroeper houdt dan de huidige configuratie.
 */
export const vernieuwFrontendConfig = (
  restUri: string,
  etag: string | null,
  timeoutMs: number = STANDAARD_TIMEOUT_MS,
): Promise<GeladenConfig | null> =>
  haalConfigOp(restUri, timeoutMs, etag, true);

export const loadFrontendConfigMetEtag = async (
  restUri: string,
  {
    timeoutMs = STANDAARD_TIMEOUT_MS,
    pogingen = STANDAARD_POGINGEN,
    wachttijdMs = STANDAARD_WACHTTIJD_MS,
  }: FrontendConfigOpties = {},
): Promise<GeladenConfig> => {
  let laatsteFout: unknown;

  for (let poging = 0; poging < Math.max(1, pogingen); poging++) {
    if (poging > 0) await wacht(wachttijdMs * 2 ** (poging - 1));

    try {
      // Zonder If-None-Match komt er nooit een 304; null is hier dus niet mogelijk.
      return (await haalConfigOp(restUri, timeoutMs)) as GeladenConfig;
    } catch (fout) {
      laatsteFout = fout;

      if (fout instanceof DefinitieveConfigFout) break;
    }
  }

  throw laatsteFout;
};

export const loadFrontendConfig = async (
  restUri: string,
  opties?: FrontendConfigOpties,
): Promise<Features> =>
  (await loadFrontendConfigMetEtag(restUri, opties)).features;

/**
 * De enige plek waar de publieke configuratie wordt opgehaald en meteen als thema
 * wordt toegepast. AppProvider en UnexpectedErrorPage deden dit allebei zelf;
 * die duplicatie liep het risico op twee verschillende foutgedragingen.
 */
export const loadAndApplyFrontendConfigMetEtag = async (
  restUri: string,
  opties?: FrontendConfigOpties,
): Promise<GeladenConfig> => {
  const geladen = await loadFrontendConfigMetEtag(restUri, opties);

  applyFrontendTheme(geladen.features);

  return geladen;
};

export const loadAndApplyFrontendConfig = async (
  restUri: string,
  opties?: FrontendConfigOpties,
): Promise<Features> => {
  const features = await loadFrontendConfig(restUri, opties);

  applyFrontendTheme(features);

  return features;
};

const FAVICON_TYPES: Record<string, string> = {
  svg: "image/svg+xml",
  png: "image/png",
  jpg: "image/jpeg",
  jpeg: "image/jpeg",
  webp: "image/webp",
  ico: "image/x-icon",
};

/** Het mediatype volgt uit de data-URI of de bestandsextensie; is het onbekend, dan blijft het weg. */
const faviconType = (favicon: string): string | undefined => {
  const dataType = /^data:(image\/[a-z0-9.+-]+)[;,]/i.exec(favicon)?.[1];

  if (dataType) return dataType.toLowerCase();

  const pad = favicon.split(/[?#]/)[0];
  const extensie = /\.([a-z0-9]+)$/i.exec(pad)?.[1]?.toLowerCase();

  return extensie ? FAVICON_TYPES[extensie] : undefined;
};

/**
 * Zet de favicon van de tenant op het ene `<link rel="icon">`: een bestaand element wordt aangepast, zodat een tweede toepassing
 * het niet verdubbelt. Zonder favicon blijft de vaste uit index.html staan.
 */
const applyFavicon = (favicon: string | undefined) => {
  if (!favicon) return;

  const link =
    document.head.querySelector<HTMLLinkElement>("link[rel=icon]") ??
    document.head.appendChild(document.createElement("link"));
  const type = faviconType(favicon);

  link.rel = "icon";
  link.removeAttribute("sizes");
  if (type) link.type = type;
  else link.removeAttribute("type");
  link.href = favicon;
};

export const applyFrontendTheme = (features: Features) => {
  const styleId = "nl-portal-frontend-theme";
  const styleNode =
    document.querySelector<HTMLStyleElement>(`style#${styleId}`) ||
    document.createElement("style");
  const themeClass = features.properties.themeClass;

  styleNode.id = styleId;
  styleNode.nonce =
    document.querySelector<HTMLMetaElement>("meta[name='csp-nonce']")
      ?.content || "";
  styleNode.textContent = features.theme.style ?? "";
  document.head.appendChild(styleNode);
  applyFavicon(features.theme.favicon);

  if (themeClass) {
    document.documentElement.classList.add(themeClass);
  }
};
