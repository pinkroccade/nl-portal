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

/** Wat een limiet over een verzoek zegt: toegestaan, of boven de limiet per herkomst-IP of boven het vangnet per tenant. */
enum class LimietUitkomst { TOEGESTAAN, IP, TENANT }

/**
 * De bouwsteen voor limieten op ongeauthenticeerde eindpunten (#551): een teller per tenant en herkomst-IP, met daarboven een ruimer
 * vangnet per tenant. Elk telt in een vast venster in de gedeelde opslag (Redis, dus over replica's): de eerste telling zet de sleutel
 * met een TTL, elke volgende telt er één bij. Het IP komt van [HerkomstIp], dus achter een vertrouwde proxy het adres van de client en
 * niet dat van de proxy.
 *
 * De limiet per IP houdt één client tegen; het vangnet per tenant begrenst wat een verspreide aanval (veel IP's) kan aanrichten, maar
 * kan zelf een hele tenant blokkeren en staat daarom ruim boven het normale verkeer. Een verzoek dat al boven de limiet per IP valt telt
 * niet mee voor het vangnet, zodat één client het budget van de tenant niet opmaakt. Het aantal sleutels is begrensd door het aantal
 * herkomst-IP's in één venster plus één per tenant.
 *
 * @param naam het onderdeel in de sleutel (`nlp:limiet:<naam>:...`), per eindpunt een eigen teller.
 */
open class TenantIpLimiet(
    private val naam: String,
    private val opslag: EenmaligeOpslag,
    private val maximumPerIp: Int,
    private val maximumPerTenant: Int,
    private val venster: Duration,
) {
    init {
        require(maximumPerIp > 0) { "De limiet per IP van $naam moet positief zijn" }
        require(maximumPerTenant >= maximumPerIp) { "Het vangnet per tenant van $naam mag niet onder de limiet per IP liggen" }
        require(!venster.isZero && !venster.isNegative) { "Het venster van de limiet van $naam moet positief zijn" }
    }

    /** Telt dit verzoek mee en geeft terug of het binnen de limieten valt. */
    fun beoordeel(
        oin: String,
        ip: String,
    ): Mono<LimietUitkomst> =
        opslag.tel("nlp:limiet:$naam:$oin:$ip", venster).flatMap { perIp ->
            if (perIp > maximumPerIp) {
                Mono.just(LimietUitkomst.IP)
            } else {
                opslag.tel("nlp:limiet:$naam:$oin", venster).map { if (it > maximumPerTenant) LimietUitkomst.TENANT else LimietUitkomst.TOEGESTAAN }
            }
        }
}

/** De limiet op login-starts (`/oauth2/authorization/{oin}`): elke start maakt een pre-auth-sleutel in Redis die (bij `noeviction`) pas na de TTL verdwijnt. */
class InlogStartLimiet(
    opslag: EenmaligeOpslag,
    maximumPerIp: Int,
    maximumPerTenant: Int,
    venster: Duration,
) : TenantIpLimiet("login", opslag, maximumPerIp, maximumPerTenant, venster) {
    companion object {
        const val STANDAARD_MAXIMUM_PER_IP = 30
        const val STANDAARD_MAXIMUM_PER_TENANT = 1500
        val STANDAARD_VENSTER: Duration = Duration.ofMinutes(1)
    }
}

/**
 * De limiet op het back-channel-logout-endpoint: ongeauthenticeerd, en elk verzoek kan een JWKS-ophaling of Redis-werk kosten. De IdP
 * stuurt van één of enkele adressen en bij "alles uitloggen" één verzoek per sessie, dus de limieten staan ruim.
 */
class LogoutLimiet(
    opslag: EenmaligeOpslag,
    maximumPerIp: Int,
    maximumPerTenant: Int,
    venster: Duration,
) : TenantIpLimiet("logout", opslag, maximumPerIp, maximumPerTenant, venster) {
    companion object {
        const val STANDAARD_MAXIMUM_PER_IP = 300
        const val STANDAARD_MAXIMUM_PER_TENANT = 600
        val STANDAARD_VENSTER: Duration = Duration.ofMinutes(1)
    }
}