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
package nl.nlportal.architecture.fixtures.configvio.feature

import org.springframework.boot.context.properties.ConfigurationProperties

/** Een feature-module met een runtimebrede instelling, niet op de allowlist. */
@ConfigurationProperties(prefix = "fixture.nieuw")
class NieuweRuntimebredeConfig {
    var url: String = ""
}

/** Staat op de allowlist van de bewijstest. */
@ConfigurationProperties(prefix = "fixture.toegestaan")
class ToegestaneConfig {
    var url: String = ""
}

/** Staat op de allowlist, maar draagt de annotatie niet meer: de vermelding is verouderd. */
class NietMeerGeconfigureerd {
    var url: String = ""
}