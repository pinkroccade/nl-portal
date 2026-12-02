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

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.security.oauth2.client.registration.ClientRegistration
import org.springframework.security.oauth2.core.AuthorizationGrantType
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm
import java.time.Instant
import java.util.Date

/** Het ID-token mag alleen met het afgesproken algoritme zijn ondertekend (#551), niet met het algoritme dat het token zelf noemt. */
class IdTokenAlgoritmeTest {
    @Test
    fun `het verwachte algoritme van het ID-token staat vast op dat van het realm-template`() {
        assertThat(BffNamen.ID_TOKEN_ALGORITME).isEqualTo(SignatureAlgorithm.RS256)
    }

    @Test
    fun `een ID-token met een ander algoritme dan het afgesproken wordt afgewezen`() {
        val tenant = BffTestOmgeving.bosrand
        val registratie =
            ClientRegistration
                .withRegistrationId(tenant.oin.value)
                .clientId(tenant.clientId)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost/cb")
                .authorizationUri("http://localhost/auth")
                .tokenUri("http://localhost/token")
                .jwkSetUri(BffTestOmgeving.provider.jwksUrl(tenant.naam).toString())
                .issuerUri(tenant.issuer)
                .build()
        val sleutel = RSAKeyGenerator(3072).keyID("onbekend").algorithm(JWSAlgorithm.PS256).generate()
        val token =
            SignedJWT(
                JWSHeader.Builder(JWSAlgorithm.PS256).keyID("onbekend").build(),
                JWTClaimsSet
                    .Builder()
                    .subject("x")
                    .issuer(tenant.issuer)
                    .audience(tenant.clientId)
                    .expirationTime(Date.from(Instant.now().plusSeconds(60)))
                    .build(),
            ).apply { sign(RSASSASigner(sleutel)) }
                .serialize()

        assertThatThrownBy { idTokenDecoderFactory().createDecoder(registratie).decode(token).block() }
            .hasMessageContaining("algorithm")
    }
}