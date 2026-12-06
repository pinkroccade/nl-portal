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
import { ComponentProps } from "react";
import { ApiProvider } from "@nl-portal/nl-portal-api";
import { useFrontendConfig } from "../contexts/FrontendConfigContext";

type Props = Omit<
  ComponentProps<typeof ApiProvider>,
  "onModuleNietBeschikbaar" | "onKoppelingsfout" | "onNetwerkfout"
>;

/**
 * De `ApiProvider` gekoppeld aan de frontendconfiguratie: een `MODULE_NOT_AVAILABLE`-fout markeert de module als uit en haalt de
 * configuratie opnieuw op, een koppelingsfout of netwerkfout haalt hem direct opnieuw op (ADR 0028). Staat binnen de `FrontendConfigProvider`.
 */
export const FrontendApiProvider = (props: Props) => {
  const { markeerModuleUit, ververs } = useFrontendConfig();

  return (
    <ApiProvider
      {...props}
      onModuleNietBeschikbaar={markeerModuleUit}
      onKoppelingsfout={() => void ververs({ direct: true })}
      onNetwerkfout={() => void ververs({ direct: true })}
    />
  );
};

export default FrontendApiProvider;
