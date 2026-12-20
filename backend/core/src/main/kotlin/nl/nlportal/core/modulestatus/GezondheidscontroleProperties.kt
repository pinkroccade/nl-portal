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
package nl.nlportal.core.modulestatus

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

/**
 * De instellingen onder `nl-portal.gezondheidscontrole` (#667). Per koppeling van elke tenant gaat elke [interval] één lichte `GET` op de
 * basis-URL van de bron, met een eigen [timeout] (korter dan die van echte aanroepen). Een koppeling is `degraded` na [drempel]
 * opeenvolgende mislukkingen en herstelt na één succes. Met [enabled] uit blijft alleen de passieve stand over.
 */
@ConfigurationProperties(prefix = "nl-portal.gezondheidscontrole")
data class GezondheidscontroleProperties(
    val enabled: Boolean = true,
    val interval: Duration = Duration.ofSeconds(30),
    val timeout: Duration = Duration.ofSeconds(5),
    val drempel: Int = STANDAARD_DREMPEL,
) {
    companion object {
        /** De enige standaard van de drempel; [ModuleStatusRegistry] neemt hem over voor code die geen instelling meegeeft. */
        const val STANDAARD_DREMPEL = 3
    }

    init {
        require(!interval.isNegative && !interval.isZero) { "nl-portal.gezondheidscontrole.interval moet positief zijn" }
        require(!timeout.isNegative && !timeout.isZero) { "nl-portal.gezondheidscontrole.timeout moet positief zijn" }
        require(drempel >= 1) { "nl-portal.gezondheidscontrole.drempel moet minstens 1 zijn" }
    }
}