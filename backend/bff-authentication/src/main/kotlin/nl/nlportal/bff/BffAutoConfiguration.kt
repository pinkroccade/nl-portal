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
package nl.nlportal.bff

import nl.nlportal.core.security.config.HttpSecurityConfigurer
import nl.nlportal.core.tenancy.Omgevingstype
import nl.nlportal.core.tenancy.TenancyAutoConfiguration
import nl.nlportal.core.tenancy.SLEUTELMAP
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.tenancy.TrustedProxies
import org.springframework.boot.context.properties.bind.Bindable
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.core.env.Environment
import org.springframework.session.ReactiveSessionRepository
import org.springframework.web.server.session.CookieWebSessionIdResolver
import org.springframework.web.server.session.WebSessionIdResolver
import java.nio.file.Path
import java.time.Clock
import java.time.Duration

/**
 * Het inloggen van de burger: de backend is de backend-for-frontend (ADR 0022, epic #499). Staat alleen aan met tenancy (de
 * client-registratie komt uit het tenantbestand); zonder tenancy is er geen login en blijft alles buiten de uitzonderingen
 * onbereikbaar.
 *
 * Runtime-brede configuratie: `nl-portal.authentication.broker-url` (de publieke basis-URL van Keycloak; elke issuer valt
 * eronder) en de Redis-verbinding (`spring.data.redis.*`, met ACL, TLS buiten lokaal en zonder persistentie).
 */
@AutoConfiguration(
    after = [TenancyAutoConfiguration::class],
    beforeName = ["org.springframework.boot.webflux.autoconfigure.WebSessionIdResolverAutoConfiguration"],
    afterName = ["org.springframework.boot.data.redis.autoconfigure.DataRedisReactiveAutoConfiguration"],
)
@ConditionalOnBean(TenantDirectory::class)
@Import(BffRedisConfiguration::class)
class BffAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(Clock::class)
    fun bffClock(): Clock = Clock.systemUTC()

    @Bean
    @ConditionalOnMissingBean(Beveiligingsgebeurtenissen::class)
    fun beveiligingsgebeurtenissen(): Beveiligingsgebeurtenissen = LogBeveiligingsgebeurtenissen()

    @Bean
    fun tenantClientRegistraties(
        tenants: TenantDirectory,
        environment: Environment,
        indeling: ObjectProvider<IdpEindpuntenIndeling>,
    ): TenantClientRegistraties {
        BrokerBasis.controleer(tenants.tenants, environment.getRequiredProperty("nl-portal.authentication.broker-url"))
        val sleutelmap = Path.of(environment.getRequiredProperty(SLEUTELMAP))
        return TenantClientRegistraties(tenants.tenants, TenantClientSleutels.laad(tenants.tenants, sleutelmap), indeling.getIfAvailable { KeycloakEindpunten })
    }

    @Bean
    fun preAutorisatieRepository(opslag: EenmaligeOpslag) = PreAutorisatieRepository(opslag, FLOW_LEVENSDUUR)

    /**
     * De sleutel waarmee de identiteit in de sessie wordt versleuteld (#796): `nl-portal.authentication.bff.sessie-sleutel`, 32 byte als
     * base64 (uit de secret store, per cel). Zonder sleutel start de runtime alleen als elke tenant een ontwikkelomgeving is; dan geldt een
     * willekeurige sleutel per proces (sessies overleven geen herstart en zijn niet te delen tussen replica's).
     */
    @Bean
    @ConditionalOnMissingBean(SessieVersleuteling::class)
    fun sessieVersleuteling(
        tenants: TenantDirectory,
        environment: Environment,
    ): SessieVersleuteling =
        SessieVersleuteling.uitConfiguratie(
            environment.getProperty(SESSIE_SLEUTEL),
            tenants.tenants.all { it.omgevingstype == Omgevingstype.ONTWIKKELING },
            Binder
                .get(environment)
                .bind(SESSIE_SLEUTELS, Bindable.listOf(SessieSleutelInstelling::class.java))
                .orElseGet { emptyList() }
                .orEmpty(),
        )

    @Bean
    fun sessieSecurityContextRepository(
        clock: Clock,
        tenants: TenantDirectory,
        register: OidcSessieRegister,
        gebeurtenissen: Beveiligingsgebeurtenissen,
        versleuteling: SessieVersleuteling,
    ) = SessieSecurityContextRepository(clock, tenants, register, gebeurtenissen, versleuteling)

    @Bean
    @ConditionalOnMissingBean(LogoutTokenDecoders::class)
    fun logoutTokenDecoders(clock: Clock): LogoutTokenDecoders = JwksLogoutTokenDecoders(clock)

    @Bean
    fun logoutTokenValidator(
        registraties: TenantClientRegistraties,
        decoders: LogoutTokenDecoders,
        clock: Clock,
    ) = LogoutTokenValidator(registraties, decoders, clock)

    @Bean
    fun backchannelLogoutVerwerker(
        opslag: EenmaligeOpslag,
        register: OidcSessieRegister,
        sessies: ReactiveSessionRepository<*>,
    ) = BackchannelLogoutVerwerker(opslag, register, sessies)

    @Bean
    fun backchannelLogoutController(
        tenants: TenantDirectory,
        validator: LogoutTokenValidator,
        verwerker: BackchannelLogoutVerwerker,
        gebeurtenissen: Beveiligingsgebeurtenissen,
        limiet: LogoutLimiet,
        herkomst: HerkomstIp,
    ) = BackchannelLogoutController(tenants, validator, verwerker, gebeurtenissen, limiet, herkomst)

    @Bean
    fun tenantOriginFilter(tenants: TenantDirectory) = TenantOriginFilter(tenants)

    @Bean
    fun originRegelFilter(
        tenants: TenantDirectory,
        gebeurtenissen: Beveiligingsgebeurtenissen,
    ) = OriginRegelFilter(tenants, gebeurtenissen)

    @Bean
    fun registratiePadFilter(
        tenants: TenantDirectory,
        preAuth: PreAutorisatieRepository,
        gebeurtenissen: Beveiligingsgebeurtenissen,
    ) = RegistratiePadFilter(tenants, preAuth, gebeurtenissen)

    @Bean
    fun sessieBewakingFilter(
        clock: Clock,
        tenants: TenantDirectory,
        gebeurtenissen: Beveiligingsgebeurtenissen,
        register: OidcSessieRegister,
        versleuteling: SessieVersleuteling,
    ) = SessieBewakingFilter(clock, tenants, gebeurtenissen, register, versleuteling)

    /**
     * Het herkomst-IP voor de limieten: achter een vertrouwde proxy (`nl-portal.tenancy.trusted-proxies`, dezelfde lijst als voor de
     * tenantresolutie) het adres van de client, anders dat van de verbinding.
     */
    @Bean
    fun herkomstIp(environment: Environment) =
        HerkomstIp(
            TrustedProxies(
                Binder
                    .get(environment)
                    .bind("nl-portal.tenancy.trusted-proxies", Bindable.listOf(String::class.java))
                    .orElse(emptyList<String>())
                    .orEmpty(),
            ),
        )

    /**
     * De limiet op login-starts per herkomst-IP en per tenant (#551); instelbaar met `nl-portal.authentication.bff.login-start-limiet.maximum`
     * (per IP), `.maximum-per-tenant` (vangnet) en `.venster`.
     */
    @Bean
    fun inlogStartLimiet(
        opslag: EenmaligeOpslag,
        environment: Environment,
    ) = InlogStartLimiet(
        opslag,
        environment.getProperty("nl-portal.authentication.bff.login-start-limiet.maximum", Int::class.java, InlogStartLimiet.STANDAARD_MAXIMUM_PER_IP),
        environment.getProperty("nl-portal.authentication.bff.login-start-limiet.maximum-per-tenant", Int::class.java, InlogStartLimiet.STANDAARD_MAXIMUM_PER_TENANT),
        environment.getProperty("nl-portal.authentication.bff.login-start-limiet.venster", Duration::class.java, InlogStartLimiet.STANDAARD_VENSTER),
    )

    /** De limiet op het back-channel-logout-endpoint; instelbaar met `nl-portal.authentication.bff.logout-limiet.maximum`, `.maximum-per-tenant` en `.venster`. */
    @Bean
    fun logoutLimiet(
        opslag: EenmaligeOpslag,
        environment: Environment,
    ) = LogoutLimiet(
        opslag,
        environment.getProperty("nl-portal.authentication.bff.logout-limiet.maximum", Int::class.java, LogoutLimiet.STANDAARD_MAXIMUM_PER_IP),
        environment.getProperty("nl-portal.authentication.bff.logout-limiet.maximum-per-tenant", Int::class.java, LogoutLimiet.STANDAARD_MAXIMUM_PER_TENANT),
        environment.getProperty("nl-portal.authentication.bff.logout-limiet.venster", Duration::class.java, LogoutLimiet.STANDAARD_VENSTER),
    )

    /** De logout van de IdP-sessie vóór een login (ADR 0034); een test vervangt hem om een storing te nabootsen. */
    @Bean
    @ConditionalOnMissingBean(SessieBeeindiger::class)
    fun sessieBeeindiger(
        registraties: TenantClientRegistraties,
        versleuteling: SessieVersleuteling,
    ) = SessieBeeindiger(registraties, versleuteling)

    @Bean
    fun bffSecurityConfigurer(
        registraties: TenantClientRegistraties,
        limiet: InlogStartLimiet,
        herkomst: HerkomstIp,
        preAuth: PreAutorisatieRepository,
        contextRepository: SessieSecurityContextRepository,
        tenants: TenantDirectory,
        clock: Clock,
        gebeurtenissen: Beveiligingsgebeurtenissen,
        versleuteling: SessieVersleuteling,
        beeindiger: SessieBeeindiger,
    ): HttpSecurityConfigurer {
        val uitlog = UitlogHandler(registraties, tenants, gebeurtenissen, versleuteling)
        return BffSecurityConfigurer(
            registraties = registraties,
            preAuth = preAuth,
            startResolver = InlogStartResolver(registraties, tenants, clock, gebeurtenissen, limiet, herkomst, beeindiger),
            manager = BffAuthenticationManager.voor(registraties, tenants),
            contextRepository = contextRepository,
            succes = InlogSuccesHandler(gebeurtenissen),
            falen = InlogFalenHandler(gebeurtenissen),
            uitlog = uitlog,
            gebeurtenissen = gebeurtenissen,
        )
    }

    @Bean
    fun sessieController(tenants: TenantDirectory) = SessieController(tenants)

    /** De sessiecookie: `__Host-Http-`, `HttpOnly`, `Secure`, `Path=/`, geen `Domain`, `SameSite=Strict`. */
    @Bean
    fun bffWebSessionIdResolver(): WebSessionIdResolver =
        CookieWebSessionIdResolver().apply {
            cookieName = BffNamen.SESSIE_COOKIE
            addCookieInitializer {
                it
                    .httpOnly(true)
                    .secure(true)
                    .path("/")
                    .sameSite("Strict")
            }
        }

    private companion object {
        val FLOW_LEVENSDUUR: Duration = Duration.ofMinutes(5)
        const val SESSIE_SLEUTEL = "nl-portal.authentication.bff.sessie-sleutel"
        const val SESSIE_SLEUTELS = "nl-portal.authentication.bff.sessie-sleutels"
    }
}