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
/** Of een module voor de tenant aan staat (`modules` in `GET /api/public/frontend`). */
export interface FrontendModule {
  enabled: boolean;
}

export interface Features {
  theme: {
    logo: string;
    style: string;
  };
  properties: {
    custom: Record<string, string | number>;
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
    custom: Record<string, boolean>;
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

type FeaturesResponse = Omit<Features, "properties" | "toggles"> & {
  properties: Omit<Features["properties"], "custom"> & { custom: string };
  toggles: Omit<Features["toggles"], "custom"> & { custom: string };
};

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

const haalConfigOp = async (
  restUri: string,
  timeoutMs: number,
): Promise<Features> => {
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
    });

    if (!response.ok) {
      const melding = `Frontend config request failed: ${response.status}`;

      throw response.status >= 500
        ? new Error(melding)
        : new DefinitieveConfigFout(melding);
    }

    try {
      const json = (await response.json()) as FeaturesResponse;

      return {
        ...json,
        properties: {
          ...json.properties,
          custom: JSON.parse(json.properties.custom || "{}"),
        },
        toggles: {
          ...json.toggles,
          custom: JSON.parse(json.toggles.custom || "{}"),
        },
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

export const loadFrontendConfig = async (
  restUri: string,
  {
    timeoutMs = STANDAARD_TIMEOUT_MS,
    pogingen = STANDAARD_POGINGEN,
    wachttijdMs = STANDAARD_WACHTTIJD_MS,
  }: FrontendConfigOpties = {},
): Promise<Features> => {
  let laatsteFout: unknown;

  for (let poging = 0; poging < Math.max(1, pogingen); poging++) {
    if (poging > 0) await wacht(wachttijdMs * 2 ** (poging - 1));

    try {
      return await haalConfigOp(restUri, timeoutMs);
    } catch (fout) {
      laatsteFout = fout;

      if (fout instanceof DefinitieveConfigFout) break;
    }
  }

  throw laatsteFout;
};

/**
 * De enige plek waar de publieke configuratie wordt opgehaald en meteen als thema
 * wordt toegepast. AppProvider en UnexpectedErrorPage deden dit allebei zelf;
 * die duplicatie liep het risico op twee verschillende foutgedragingen.
 */
export const loadAndApplyFrontendConfig = async (
  restUri: string,
  opties?: FrontendConfigOpties,
): Promise<Features> => {
  const features = await loadFrontendConfig(restUri, opties);

  applyFrontendTheme(features);

  return features;
};

const applyFrontendTheme = (features: Features) => {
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

  if (themeClass) {
    document.documentElement.classList.add(themeClass);
  }
};
