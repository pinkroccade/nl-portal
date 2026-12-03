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
package nl.nlportal.architecture

import com.tngtech.archunit.base.DescribedPredicate
import com.tngtech.archunit.core.domain.JavaCall
import com.tngtech.archunit.core.domain.JavaClass
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

/**
 * Er is precies één authenticatiepad (ADR 0022 besluit 14, epic #499): de backend is OAuth2-client van de Keycloak-realm van de
 * tenant (BFF) en leest de identiteit uit de sessie. Er is geen resource-server, geen `JwtDecoder` en geen token exchange.
 * Anders dan [IdentityRules] geldt dit ook binnen de authenticatiemodule zelf.
 *
 * @param basisPakket het pakket dat wordt gecontroleerd.
 */
class AuthenticatiePadRules(
    private val tokenExchangeTypes: DescribedPredicate<JavaClass> = TOKEN_EXCHANGE,
) {
    /** Geen resource-serverconfiguratie en geen Bearer-pad. */
    fun geenResourceServer(): ArchRule =
        noClasses()
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.springframework.security.oauth2.server.resource..")
            .orShould()
            .callMethodWhere(
                DescribedPredicate.describe("configure a resource server") { call: JavaCall<*> ->
                    call.name == "oauth2ResourceServer" && call.targetOwner.name == "org.springframework.security.config.web.server.ServerHttpSecurity"
                },
            ).allowEmptyShould(false)
            .because("ADR 0022 besluit 14: een Bearer-token van buiten wordt nergens geaccepteerd; de browser heeft alleen een sessiecookie")

    /**
     * Geen decoder, geen Nimbus-processor en geen handtekening-verifier voor een binnenkomend token. Enige uitzondering: een exacte,
     * volledig gekwalificeerde set klassen van de back-channel-logout-validatie ([LOGOUT_VALIDATIE]), die de handtekening van het
     * logout-token van de IdP controleren; dat is geen Bearer-token van een client en geeft geen identiteit (ADR 0022 besluit 14,
     * toelichting bij back-channel logout). Geen naamafspraak: een andere klasse in hetzelfde pakket, ook met `LogoutToken` in de naam
     * (zoals een filter dat een Bearer-token als logout-token behandelt), valt er niet onder. Een nieuwe uitzondering is een bewuste
     * wijziging van deze set, met een ADR-toelichting.
     *
     * @param uitzonderingen de klassen (en hun geneste klassen en lambda's) die een decoder mogen gebruiken.
     */
    fun geenJwtDecoder(uitzonderingen: Set<String> = LOGOUT_VALIDATIE): ArchRule =
        noClasses()
            .that(
                DescribedPredicate.describe("not a logout-token validation class from the exception set") { c: JavaClass ->
                    uitzonderingen.none { c.name == it || c.name.startsWith("$it$") }
                },
            ).should()
            .dependOnClassesThat(
                DescribedPredicate.describe("a JWT decoder, a Nimbus JWT processor or a signature verifier") { c: JavaClass ->
                    c.name in DECODERS ||
                        c.packageName.startsWith("com.nimbusds.jose.proc") ||
                        c.packageName.startsWith("com.nimbusds.jwt.proc") ||
                        (c.packageName.startsWith("com.nimbusds.") && c.simpleName.endsWith("Verifier"))
                },
            ).allowEmptyShould(false)
            .because("ADR 0022 besluit 14: alleen Spring Security valideert het ID-token van de callback; er is geen eigen decoder voor een binnenkomend token")

    /** Geen token exchange. */
    fun geenTokenExchange(): ArchRule =
        noClasses()
            .should()
            .dependOnClassesThat(tokenExchangeTypes)
            .allowEmptyShould(false)
            .because("ADR 0022 besluit 14: de backend wisselt geen token om; de identiteit komt uit de sessie, niet uit een uitgewisseld access token")

    companion object {
        private val TOKEN_EXCHANGE =
            DescribedPredicate.describe<JavaClass>("a token exchange type") { c ->
                c.simpleName.contains("TokenExchange")
            }

        private val DECODERS =
            setOf(
                "org.springframework.security.oauth2.jwt.JwtDecoder",
                "org.springframework.security.oauth2.jwt.ReactiveJwtDecoder",
                "org.springframework.security.oauth2.jwt.NimbusJwtDecoder",
                "org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder",
            )

        /**
         * De klassen die de handtekening van een logout-token controleren. De bron van de sleutels ([JwkSetBron]) gebruikt geen decoder en
         * staat er dus niet in.
         */
        val LOGOUT_VALIDATIE: Set<String> =
            setOf(
                "nl.nlportal.commonground.authentication.bff.LogoutTokenDecoders",
                "nl.nlportal.commonground.authentication.bff.JwksLogoutTokenDecoders",
                "nl.nlportal.commonground.authentication.bff.LogoutTokenValidator",
            )

        val production = AuthenticatiePadRules()
    }
}