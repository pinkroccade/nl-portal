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
package nl.nlportal.documentenapi.health

import org.springframework.boot.health.contributor.AbstractHealthIndicator
import org.springframework.boot.health.contributor.Health

/**
 * Health-indicator `clamav` (#887), niet in readiness. Telt alleen mee als de virusscan verplicht is ([vereist]): zonder verplichte
 * scan is `UP` het antwoord zonder ClamAV te bevragen, zodat een storing daar geen melding geeft. De uitkomst bevat
 * geen host, poort of foutdetail.
 */
class ClamAVHealthIndicator(
    private val ping: ClamAVPing,
    private val vereist: () -> Boolean,
) : AbstractHealthIndicator("ClamAV-controle mislukt") {
    override fun doHealthCheck(builder: Health.Builder) {
        if (!vereist() || ping.isBereikbaar()) builder.up() else builder.down()
    }
}