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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.http.server.reactive.SslInfo
import org.springframework.mock.http.server.reactive.MockServerHttpRequest
import org.springframework.mock.web.server.MockServerWebExchange
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono
import java.security.cert.X509Certificate

/** Seam: een verzoek aan het beheerendpoint komt alleen door als de TLS-laag een clientcertificaat heeft gezien. */
class BeheerClientCertificaatFilterTest {
    private var doorgelaten = false
    private val keten = WebFilterChain { Mono.fromRunnable { doorgelaten = true } }

    private fun verwerk(sslInfo: SslInfo?): MockServerWebExchange {
        val request = MockServerHttpRequest.get("/actuator/modulestatus").apply { if (sslInfo != null) sslInfo(sslInfo) }.build()
        return MockServerWebExchange.from(request).also { BeheerClientCertificaatFilter().filter(it, keten).block() }
    }

    private fun sslInfo(certificaten: Array<X509Certificate>?) =
        object : SslInfo {
            override fun getSessionId() = "sessie"

            override fun getPeerCertificates() = certificaten
        }

    @Test
    fun `zonder TLS-informatie weigert het filter met 401`() {
        val exchange = verwerk(null)
        assertThat(exchange.response.statusCode).isEqualTo(HttpStatus.UNAUTHORIZED)
        assertThat(doorgelaten).isFalse()
    }

    @Test
    fun `met TLS maar zonder clientcertificaat weigert het filter met 401`() {
        for (certificaten in listOf<Array<X509Certificate>?>(null, emptyArray<X509Certificate>())) {
            doorgelaten = false
            val exchange = verwerk(sslInfo(certificaten))
            assertThat(exchange.response.statusCode).isEqualTo(HttpStatus.UNAUTHORIZED)
            assertThat(doorgelaten).isFalse()
        }
    }

    @Test
    fun `met een clientcertificaat laat het filter het verzoek door`() {
        val certificaat = org.mockito.Mockito.mock(X509Certificate::class.java)
        val exchange = verwerk(sslInfo(arrayOf(certificaat)))
        assertThat(exchange.response.statusCode).isNull()
        assertThat(doorgelaten).isTrue()
    }
}