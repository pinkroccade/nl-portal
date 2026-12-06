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
package nl.nlportal.afval.client

import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import java.time.OffsetDateTime

/** Een storting in een verzamelcontainer, zoals Diftar die geeft (`GET /stortingen`). */
@JsonIgnoreProperties(ignoreUnknown = true)
data class Storting(
    val datumTijd: OffsetDateTime,
    val fractieCode: String,
    val fractieOmschrijving: String? = null,
    val volumeInLiters: Int? = null,
    @JsonProperty("VerzamelcontainerTitel")
    val containerTitel: String? = null,
    @JsonProperty("VerzamelcontainerId")
    val containerId: String? = null,
)