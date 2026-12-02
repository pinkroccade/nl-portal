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
package nl.nlportal.commonground.authentication.bff

import reactor.core.publisher.Mono
import java.time.Duration

/**
 * De limiet op login-starts per tenant en herkomst-IP (#551). Elke start maakt een pre-auth-sleutel in Redis die (bij `noeviction`)
 * pas na de TTL verdwijnt; zonder limiet kan één client Redis volschrijven en daarmee de sessies van iedereen raken. De teller
 * staat in Redis (gedeeld tussen replica's) en is een vast venster: de eerste start zet de sleutel met een TTL, elke start telt
 * er één bij. Het IP is het adres dat de tenantresolutie van een vertrouwde proxy overneemt, anders het adres van de verbinding.
 * Het aantal sleutels is begrensd door het aantal herkomst-IP's in één venster.
 */
class InlogStartLimiet(
    private val opslag: EenmaligeOpslag,
    private val maximum: Int,
    private val venster: Duration,
) {
    init {
        require(maximum > 0) { "De limiet op login-starts moet positief zijn" }
        require(!venster.isZero && !venster.isNegative) { "Het venster van de limiet op login-starts moet positief zijn" }
    }

    /** Telt deze start mee en geeft terug of hij binnen de limiet valt. */
    fun toegestaan(
        oin: String,
        ip: String,
    ): Mono<Boolean> = opslag.tel("nlp:limiet:login:$oin:$ip", venster).map { it <= maximum }

    companion object {
        const val STANDAARD_MAXIMUM = 30
        val STANDAARD_VENSTER: Duration = Duration.ofMinutes(1)
    }
}