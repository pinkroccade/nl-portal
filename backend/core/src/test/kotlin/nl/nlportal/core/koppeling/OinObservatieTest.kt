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
package nl.nlportal.core.koppeling

import io.micrometer.common.KeyValue
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import nl.nlportal.core.tenancy.CorrelatieMdc
import nl.nlportal.core.tenancy.OinMdcBridge
import org.slf4j.MDC
import org.springframework.http.HttpMethod
import org.springframework.web.reactive.function.client.ClientRequest
import org.springframework.web.reactive.function.client.ClientRequestObservationContext
import java.net.URI

class OinObservatieTest {
    private val context = ClientRequestObservationContext(ClientRequest.create(HttpMethod.GET, URI.create("http://bron.example/x")))
    private val convention = TenantClientRequestObservationConvention()

    @AfterEach
    fun opruimen() = MDC.clear()

    @Test
    fun `een uitgaande HTTP-observatie draagt de OIN van het request`() {
        MDC.put(OinMdcBridge.MDC_SLEUTEL, "00000099000000000001")

        assertThat(convention.getLowCardinalityKeyValues(context)).contains(KeyValue.of("oin", "00000099000000000001"))
    }

    @Test
    fun `zonder request is de OIN none`() {
        assertThat(convention.getLowCardinalityKeyValues(context)).contains(KeyValue.of("oin", "none"))
    }

    @Test
    fun `de correlatieId staat alleen tijdens het blok in de MDC`() {
        val tijdens = CorrelatieMdc.metCorrelatieId("abc") { MDC.get(CorrelatieMdc.MDC_SLEUTEL) }

        assertThat(tijdens).isEqualTo("abc")
        assertThat(MDC.get(CorrelatieMdc.MDC_SLEUTEL)).isNull()
    }
}