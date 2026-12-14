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
package nl.nlportal.architecture.fixtures.statusvio

/**
 * Fixture voor een ArchUnit-bewijstest.
 *
 * Dit bestand staat bewust in een eigen pakket en bevat alleen wat de regel nodig heeft om
 * te slagen of te falen. Het is geen productiecode en wordt nergens anders gebruikt.
 * De bewijstest laadt dit pakket als aparte klassenset, zodat een overtreding hier nooit
 * de regels op de echte code beinvloedt. Pas dit bestand alleen aan samen met de regel zelf
 * en de bijbehorende bewijstest, anders kan de regel ongemerkt zijn kracht verliezen.
 * Bij twijfel: draai eerst de bewijstest en lees wat de regel meldt voordat je iets wijzigt.
 */

import nl.nlportal.core.modulestatus.ModuleStatusRegistry
import nl.nlportal.core.modulestatus.Oorzaak
import nl.nlportal.core.tenancy.Oin

class LegtSuccesVast {
    fun klaar(
        register: ModuleStatusRegistry,
        oin: Oin,
    ) = register.recordSuccess(oin, "zaken", "zakenapi")
}

class LegtFoutVast {
    fun stuk(
        register: ModuleStatusRegistry,
        oin: Oin,
    ) = register.recordFailure(oin, "zaken", "zakenapi", Oorzaak.UNREACHABLE)
}

/** Staat in de bewijstest op de ratchet-lijst. */
class OpDeRatchet {
    fun klaar(
        register: ModuleStatusRegistry,
        oin: Oin,
    ) = register.recordSuccess(oin, "zaken", "zakenapi")
}