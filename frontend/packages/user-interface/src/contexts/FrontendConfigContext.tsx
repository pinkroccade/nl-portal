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
import {
  createContext,
  ReactNode,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
} from "react";
import FullscreenSkeleton from "../components/FullscreenSkeleton";
import FrontendConfigError from "../components/FrontendConfigError";
import {
  applyFrontendTheme,
  Features,
  loadAndApplyFrontendConfigMetEtag,
  vernieuwFrontendConfig,
} from "../utils/frontend-config";

/** Terugkeer naar het tabblad ververst de configuratie hooguit eens per minuut. */
export const VERVERS_INTERVAL_MS = 60_000;
/** Een verversing na een fout (module uit, netwerk) is direct, maar een storing mag de backend niet overspoelen. */
export const VERVERS_DIRECT_MINIMUM_MS = 5_000;

interface FrontendConfigContextType {
  features: Features | undefined;
  /** Markeert een module als uit (na `MODULE_NOT_AVAILABLE`) en haalt de configuratie direct opnieuw op. */
  markeerModuleUit: (naam?: string) => void;
  /** Haalt de configuratie opnieuw op zonder de state te vervangen bij een 304; een fout houdt de huidige state. */
  ververs: (opties?: { direct?: boolean }) => Promise<void>;
}

const FrontendConfigContext = createContext<FrontendConfigContextType>({
  features: undefined,
  markeerModuleUit: () => {},
  ververs: () => Promise.resolve(),
});

/** De frontendconfiguratie (thema, logo, toggles, modules) van de tenant; leeg buiten een FrontendConfigProvider. */
export const useFrontendConfig = () => useContext(FrontendConfigContext);

/**
 * Haalt de publieke frontendconfiguratie op en past het tenantthema toe. Staat boven SessionProvider:
 * `GET /public/frontend` is anoniem, en de inlogpagina rendert vóór de rest van de app en moet al in de huisstijl
 * van de tenant staan. Bij een mislukte eerste ophaling (na time-out en herpogingen) komt een foutscherm met een
 * herhaalknop, geen eeuwig skelet.
 *
 * Verversen gaat zonder timer: bij terugkeer naar het tabblad (hooguit eens per minuut) en direct na een
 * `MODULE_NOT_AVAILABLE` of een netwerkfout, met `If-None-Match`. Een 304 en een mislukte verversing laten de state staan.
 */
export const FrontendConfigProvider = ({
  restUri,
  children,
}: {
  restUri: string;
  children: ReactNode;
}) => {
  const [features, setFeatures] = useState<Features | undefined>(undefined);
  const [fout, setFout] = useState(false);
  const [poging, setPoging] = useState(0);
  const basis = restUri.replace(/\/+$/, "");
  const etag = useRef<string | null>(null);
  const laatsteOphaling = useRef(0);
  const laatsteDirecteOphaling = useRef(0);
  const bezig = useRef(false);

  useEffect(() => {
    let vervallen = false;

    loadAndApplyFrontendConfigMetEtag(basis)
      .then((geladen) => {
        if (vervallen) return;
        etag.current = geladen.etag;
        laatsteOphaling.current = Date.now();
        setFeatures(geladen.features);
      })
      .catch((err: unknown) => {
        // eslint-disable-next-line no-console -- diagnose voor beheer; de gebruiker ziet het foutscherm met herhaalknop (setFout).
        console.error("Failed to load features:", err);
        if (!vervallen) setFout(true);
      });

    return () => {
      vervallen = true;
    };
  }, [basis, poging]);

  const ververs = useCallback(
    async ({ direct = false }: { direct?: boolean } = {}) => {
      const nu = Date.now();
      const tehoudenTegen = direct
        ? nu - laatsteDirecteOphaling.current < VERVERS_DIRECT_MINIMUM_MS
        : nu - laatsteOphaling.current < VERVERS_INTERVAL_MS;

      if (bezig.current || tehoudenTegen) return;

      bezig.current = true;
      laatsteOphaling.current = nu;
      if (direct) laatsteDirecteOphaling.current = nu;

      try {
        const geladen = await vernieuwFrontendConfig(basis, etag.current);

        // 304: ongewijzigd, de state blijft zoals hij is.
        if (!geladen) return;

        etag.current = geladen.etag;
        applyFrontendTheme(geladen.features);
        setFeatures(geladen.features);
      } catch {
        // Een mislukte verversing laat de huidige configuratie staan; het portaal blijft bruikbaar.
      } finally {
        bezig.current = false;
      }
    },
    [basis],
  );

  const markeerModuleUit = useCallback(
    (naam?: string) => {
      if (naam) {
        setFeatures((huidig) =>
          huidig
            ? {
                ...huidig,
                modules: {
                  ...huidig.modules,
                  [naam]: { enabled: false, status: "unknown" },
                },
              }
            : huidig,
        );
      }

      // Met If-None-Match: heeft de backend iets anders te melden, dan vervangt dat de lokale markering; bij een 304 blijft de module uit.
      void ververs({ direct: true });
    },
    [ververs],
  );

  useEffect(() => {
    const bijTerugkeer = () => {
      if (document.visibilityState === "visible") void ververs();
    };

    document.addEventListener("visibilitychange", bijTerugkeer);

    return () => document.removeEventListener("visibilitychange", bijTerugkeer);
  }, [ververs]);

  const waarde = useMemo(
    () => ({ features, markeerModuleUit, ververs }),
    [features, markeerModuleUit, ververs],
  );

  const probeerOpnieuw = useCallback(() => {
    setFout(false);
    setPoging((huidig) => huidig + 1);
  }, []);

  if (fout) return <FrontendConfigError onRetry={probeerOpnieuw} />;

  if (!features) return <FullscreenSkeleton />;

  return (
    <FrontendConfigContext.Provider value={waarde}>
      {children}
    </FrontendConfigContext.Provider>
  );
};

export default FrontendConfigContext;
