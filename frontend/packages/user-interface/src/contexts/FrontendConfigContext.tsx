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
  useState,
} from "react";
import FullscreenSkeleton from "../components/FullscreenSkeleton";
import FrontendConfigError from "../components/FrontendConfigError";
import { Features, loadAndApplyFrontendConfig } from "../utils/frontend-config";

interface FrontendConfigContextType {
  features: Features | undefined;
}

const FrontendConfigContext = createContext<FrontendConfigContextType>({
  features: undefined,
});

/** De frontendconfiguratie (thema, logo, toggles) van de tenant; leeg buiten een FrontendConfigProvider. */
export const useFrontendConfig = () => useContext(FrontendConfigContext);

/**
 * Haalt de publieke frontendconfiguratie één keer op en past het tenantthema toe. Staat boven SessionProvider:
 * `GET /public/frontend` is anoniem, en de inlogpagina rendert vóór de rest van de app en moet al in de huisstijl
 * van de tenant staan. Bij een mislukte ophaling (na time-out en herpogingen) komt een foutscherm met een
 * herhaalknop, geen eeuwig skelet.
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

  useEffect(() => {
    let vervallen = false;

    loadAndApplyFrontendConfig(restUri.replace(/\/+$/, ""))
      .then((geladen) => {
        if (!vervallen) setFeatures(geladen);
      })
      .catch((err: unknown) => {
        console.error("Failed to load features:", err);
        if (!vervallen) setFout(true);
      });

    return () => {
      vervallen = true;
    };
  }, [restUri, poging]);

  const probeerOpnieuw = useCallback(() => {
    setFout(false);
    setPoging((huidig) => huidig + 1);
  }, []);

  if (fout) return <FrontendConfigError onRetry={probeerOpnieuw} />;

  if (!features) return <FullscreenSkeleton />;

  return (
    <FrontendConfigContext.Provider value={{ features }}>
      {children}
    </FrontendConfigContext.Provider>
  );
};

export default FrontendConfigContext;
