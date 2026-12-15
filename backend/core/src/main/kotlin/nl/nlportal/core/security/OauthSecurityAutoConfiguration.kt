/*
 * Copyright 2015-2023 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.core.security

import nl.nlportal.core.security.config.HttpSecurityConfigurer
import nl.nlportal.core.security.config.SecurityEndpointsConfig
import nl.nlportal.core.security.config.SecurityHeadersConfig
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.http.HttpMethod
import org.springframework.security.config.Customizer.withDefaults
import org.springframework.security.config.annotation.method.configuration.EnableReactiveMethodSecurity
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity
import org.springframework.security.config.web.server.ServerHttpSecurity
import org.springframework.security.web.server.SecurityWebFilterChain
import org.springframework.security.web.server.header.ReferrerPolicyServerHttpHeadersWriter
import org.springframework.security.web.server.header.XFrameOptionsServerHttpHeadersWriter
import org.springframework.web.cors.reactive.CorsWebFilter
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource
import java.time.Duration

/**
 * De gemeenschappelijke beveiligingsketen: headers, CORS en de paden die zonder sessie bereikbaar zijn. Het
 * authenticatiepad is er niet in vastgelegd: dat levert de authenticatiemodule als [HttpSecurityConfigurer] (de BFF,
 * ADR 0022). Er is geen resource-server en geen Bearer-pad; zonder BFF is alles buiten de uitzonderingen onbereikbaar
 * (fail-closed).
 */
@AutoConfiguration
@EnableWebFluxSecurity
@EnableReactiveMethodSecurity
@EnableConfigurationProperties(CorsPathConfiguration::class, SecurityHeadersConfig::class, SecurityEndpointsConfig::class)
class OauthSecurityAutoConfiguration {
    @Bean
    fun springSecurityWebFilterChain(
        http: ServerHttpSecurity,
        corsPathConfiguration: CorsPathConfiguration,
        securityConfigurers: List<HttpSecurityConfigurer>,
        securityHeadersConfig: SecurityHeadersConfig,
        securityEndpointsConfig: SecurityEndpointsConfig,
    ): SecurityWebFilterChain {
        securityConfigurers.forEach { it.configure(http) }

        return http
            .headers { h ->
                // De lambda gaf SAMEORIGIN alleen terug zonder de modus in te stellen; het effectieve gedrag was altijd de
                // Spring-standaard DENY. Hier expliciet gemaakt; SAMEORIGIN (zoals het ASVS-rapport vermeldt) is een apart besluit.
                h.frameOptions { it.mode(XFrameOptionsServerHttpHeadersWriter.Mode.DENY) }
                h.xssProtection(withDefaults())
                h.cache(withDefaults())
                securityHeadersConfig.contentSecurityPolicy?.let { spec ->
                    h.contentSecurityPolicy {
                        it.policyDirectives(spec)
                    }
                }
                h.hsts { c ->
                    c
                        .maxAge(Duration.ofDays(securityHeadersConfig.hstsMaxAgeInDays))
                        .includeSubdomains(true)
                        .preload(true)
                }
                h.contentTypeOptions(withDefaults())
                h.referrerPolicy { c ->
                    c.policy(ReferrerPolicyServerHttpHeadersWriter.ReferrerPolicy.SAME_ORIGIN)
                }
            }.authorizeExchange {
                it.pathMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                it.pathMatchers("/graphiql").permitAll()
                it.pathMatchers("/graphql").permitAll()
                it
                    .pathMatchers("/actuator/health", "/actuator/health/**")
                    .permitAll()
                    .apply {
                        securityEndpointsConfig.unsecured.forEach { endpoint ->
                            it.pathMatchers(endpoint).permitAll()
                        }
                    }
                it.anyExchange().authenticated()
            }.build()
    }

    @Bean
    fun corsWebFilter(corsPathConfiguration: CorsPathConfiguration): CorsWebFilter {
        val source = UrlBasedCorsConfigurationSource()

        corsPathConfiguration.cors.forEach {
            source.registerCorsConfiguration(it.path, it.config)
        }

        return CorsWebFilter(source)
    }
}