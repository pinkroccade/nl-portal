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
package nl.nlportal.architecture.fixtures.authvio

import org.springframework.security.config.web.server.ServerHttpSecurity
import org.springframework.security.oauth2.client.endpoint.TokenExchangeGrantRequest
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder

/** Een tweede authenticatiepad: een resource-server in de beveiligingsketen. */
class ConfiguresResourceServer {
    fun configure(http: ServerHttpSecurity) = http.oauth2ResourceServer { it.jwt { } }
}

/** Een tweede authenticatiepad: een decoder die een binnenkomend token valideert. */
class HoldsJwtDecoder {
    fun decoder(decoder: ReactiveJwtDecoder) = decoder
}

/** Een tweede authenticatiepad: token exchange. */
class DoesTokenExchange {
    fun type(): Class<*> = TokenExchangeGrantRequest::class.java
}

class UsesJwtProcessor {
    fun processor(): Class<*> = com.nimbusds.jwt.proc.DefaultJWTProcessor::class.java
}

class UsesSignatureVerifier {
    fun verifier(): Class<*> = com.nimbusds.jose.crypto.RSASSAVerifier::class.java
}