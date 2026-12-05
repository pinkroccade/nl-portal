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
import { createContext } from "react";
import type { SessieStatus } from "./sessie";

export type SessionContextInterface = {
  sessie: SessieStatus;
  isCompany: boolean;
  isProxy: boolean;
  /** De backend gaf 401: de sessie is verlopen. De provider toont dan de melding en een weg terug naar inloggen. */
  markeerVerlopen: () => void;
  logout: () => void;
};

/**
 * Het contextobject staat los van SessionProvider, zodat ProtectedApp en useLogout het kunnen lezen zonder de provider
 * te importeren (de provider rendert ProtectedApp: anders ontstaat een importcyclus).
 */
const SessionContext = createContext<SessionContextInterface>(
  {} as SessionContextInterface,
);

export default SessionContext;
