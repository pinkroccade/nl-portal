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

import com.nimbusds.jwt.SignedJWT
import nl.nlportal.core.modulegate.ModuleEndpoint
import nl.nlportal.core.tenancy.TenantContext
import nl.nlportal.core.tenancy.TenantDefinition
import nl.nlportal.core.tenancy.TenantDirectory
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.oauth2.client.registration.ClientRegistration
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.jwt.BadJwtException
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtTimestampValidator
import org.springframework.security.oauth2.jwt.JwtTypeValidator
import org.springframework.security.oauth2.jwt.JwtValidationException
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder
import org.springframework.session.ReactiveSessionRepository
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ServerWebExchange
import reactor.core.publisher.Mono
import java.text.ParseException
import java.time.Clock
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/** Een logout-token dat niet voldoet: een vaste [reden], nooit tokeninhoud in de melding. */
class LogoutTokenFout(
    val reden: Reden,
    val actor: Actor? = null,
) : RuntimeException("Logout-token geweigerd (${reden.code})")

/** Een volledig gevalideerd logout-token van tenant [oin]: wat er nodig is om de sessies te beëindigen. */
data class GeldigLogoutToken(
    val oin: String,
    val issuer: String,
    val sid: String,
    val subject: String?,
    val jti: String,
)

/** Hoe de handtekening van een logout-token wordt gecontroleerd; de standaard haalt de sleutels op bij de JWKS van de realm van de tenant. */
fun interface LogoutTokenDecoders {
    fun voor(registratie: ClientRegistration): ReactiveJwtDecoder
}

/**
 * De standaardvalidatie van Spring accepteert alleen `typ: JWT`, maar Keycloak ondertekent een logout-token met `typ: logout+jwt` (expliciete
 * typering, OIDC Back-Channel Logout). We toetsen de tijdsclaims en laten uitsluitend `logout+jwt` toe, zoals ASVS 5.0 10.5.5 eist; `JWT`,
 * een ontbrekend `typ` en elk ander type (zoals `at+jwt`) is geen logout-token. De overige claims toetst [LogoutTokenValidator.controleerClaims].
 */
internal fun logoutTokenValidatie(clock: Clock): OAuth2TokenValidator<Jwt> =
    DelegatingOAuth2TokenValidator(
        JwtTimestampValidator(Duration.ofSeconds(60)).apply { setClock(clock) },
        JwtTypeValidator("logout+jwt"),
    )

/**
 * De JWKS van de realm (interne basis-URL), met [BffNamen.ID_TOKEN_ALGORITME] als enige toegestane algoritme; één decoder per tenant.
 * De sleutels komen uit een [JwkSetBron] met een cooldown: Springs eigen `withJwkSetUri` haalt de JWKS opnieuw op voor elk token met een
 * onbekende `kid`, en dit endpoint is ongeauthenticeerd, dus een aanvaller kon de realm zo met ophaalverzoeken bestoken.
 */
class JwksLogoutTokenDecoders(
    private val clock: Clock = Clock.systemUTC(),
) : LogoutTokenDecoders {
    private val decoders = ConcurrentHashMap<String, ReactiveJwtDecoder>()

    override fun voor(registratie: ClientRegistration): ReactiveJwtDecoder =
        decoders.computeIfAbsent(registratie.registrationId) {
            NimbusReactiveJwtDecoder
                .withJwkSource(JwkSetBron(checkNotNull(registratie.providerDetails.jwkSetUri), clock))
                .jwsAlgorithm(BffNamen.ID_TOKEN_ALGORITME)
                .build()
                .apply { setJwtValidator(logoutTokenValidatie(clock)) }
        }
}

/**
 * De volledige validatie van een logout-token (OIDC Back-Channel Logout 1.0 par. 2.4 en 2.6, RFC 8725) voor de tenant van de host:
 *
 *  - het token is een ondertekende JWT met het algoritme van de realm en een `iss` die exact de issuer van de tenant is; een token van een
 *    andere tenant wordt geweigerd voordat er een sleutel wordt opgehaald;
 *  - de handtekening klopt met de sleutels van de realm van de tenant;
 *  - `aud` bevat de client van de tenant, `iat` is aanwezig en niet te oud of uit de toekomst, een aanwezige `exp` is niet verstreken;
 *  - `events` bevat de back-channel-logout-gebeurtenis, `nonce` ontbreekt (anders is het een ID-token), `jti` is aanwezig en `sid` is er
 *    (het register is op `sid` gebouwd; Keycloak stuurt hem mee met `backchannel.logout.session.required`).
 *
 * De replaybescherming op `jti` staat bij de [BackchannelLogoutVerwerker].
 */
class LogoutTokenValidator(
    private val registraties: TenantClientRegistraties,
    private val decoders: LogoutTokenDecoders,
    private val clock: Clock,
) {
    fun valideer(
        tenant: TenantDefinition,
        token: String,
    ): Mono<GeldigLogoutToken> {
        // Ook de claims worden binnen de try gelezen: een geldige kop met een kapotte payload geeft een ParseException bij `jwtClaimsSet`.
        val ondertekend: SignedJWT
        val issuer: String?
        try {
            ondertekend = SignedJWT.parse(token)
            issuer = ondertekend.jwtClaimsSet.issuer
        } catch (e: ParseException) {
            return Mono.error(LogoutTokenFout(Reden.LOGOUT_TOKEN_CLAIMS))
        }
        if (ondertekend.header.algorithm.name != BffNamen.ID_TOKEN_ALGORITME.name) return Mono.error(LogoutTokenFout(Reden.LOGOUT_TOKEN_HANDTEKENING))
        if (issuer != tenant.authenticatie.issuer) return Mono.error(LogoutTokenFout(Reden.TENANT))
        val registratie = registraties.voor(tenant.oin)
        return decoders
            .voor(registratie)
            .decode(token)
            .onErrorMap({ it !is LogoutTokenFout }) {
                when (it) {
                    is JwtValidationException -> LogoutTokenFout(Reden.LOGOUT_TOKEN_CLAIMS)
                    is BadJwtException -> LogoutTokenFout(Reden.LOGOUT_TOKEN_HANDTEKENING)
                    else -> LogoutTokenFout(Reden.LOGOUT_TOKEN_HANDTEKENING)
                }
            }.map { controleerClaims(tenant, registratie.clientId, it) }
    }

    private fun controleerClaims(
        tenant: TenantDefinition,
        clientId: String,
        jwt: Jwt,
    ): GeldigLogoutToken {
        val nu = clock.instant()
        val claims = jwt.claims
        val sid = claims["sid"] as? String
        val subject = claims["sub"] as? String
        val jti = jwt.id
        val uitgegeven = jwt.issuedAt
        val verloopt = jwt.expiresAt
        val fout =
            when {
                jwt.issuer?.toString() != tenant.authenticatie.issuer -> true
                clientId !in jwt.audience.orEmpty() -> true
                uitgegeven == null || uitgegeven.isAfter(nu.plus(SCHEEFLOOP)) || uitgegeven.isBefore(nu.minus(MAX_LEEFTIJD)) -> true
                verloopt != null && !nu.isBefore(verloopt.plus(SCHEEFLOOP)) -> true
                (claims["events"] as? Map<*, *>)?.get(BffNamen.LOGOUT_EVENT) !is Map<*, *> -> true
                "nonce" in claims -> true
                jti.isNullOrBlank() || jti.length > MAX_ID_LENGTE -> true
                sid.isNullOrBlank() || sid.length > MAX_ID_LENGTE -> true
                claims["sub"] != null && subject == null -> true
                else -> false
            }
        if (fout) throw LogoutTokenFout(Reden.LOGOUT_TOKEN_CLAIMS, subject?.takeIf { it.isNotEmpty() }?.let { Actor(tenant.authenticatie.issuer, it) })
        return GeldigLogoutToken(tenant.oin.value, tenant.authenticatie.issuer, checkNotNull(sid), subject, checkNotNull(jti))
    }

    companion object {
        /** Een logout-token is een gebeurtenis van nu: wie ouder is dan dit, is geen verse logout. */
        val MAX_LEEFTIJD: Duration = Duration.ofMinutes(2)

        val SCHEEFLOOP: Duration = Duration.ofSeconds(60)
        const val MAX_ID_LENGTE = 200
    }
}

/**
 * Beëindigt de portaalsessies van een gevalideerd logout-token, in deze volgorde:
 *
 *  1. een al verwerkte `jti` is een replay (de `jti` staat in de gedeelde opslag, dus ook over replica's);
 *  2. de tombstone van de `sid` wordt vastgelegd ([OidcSessieRegister.markeerBeeindigd]), vóór het register wordt geleegd: een login die
 *     gelijktijdig klaar is en zich na het legen registreert, toetst de tombstone en overleeft niet; de sessiebewaking toetst hem bij elk request;
 *  3. het register noemt de portaalsessies bij de `sid` van de tenant en elke daarvan wordt verwijderd uit de gedeelde sessiestore, maar alleen als
 *     hij werkelijk bij de tenant hoort;
 *  4. pas daarna wordt de `jti` vastgelegd. Faalt een stap, dan blijft de `jti` vrij en is een herhaling van de IdP veilig (en de tombstone houdt
 *     een sessie die de verwijdering miste toch buiten). Twee gelijktijdige leveringen van dezelfde `jti` doen allebei hetzelfde werk, wat
 *     idempotent is.
 *
 * Een `sid` zonder sessies is geen fout: de burger kan al uitgelogd zijn of de sessie kan verlopen zijn.
 */
class BackchannelLogoutVerwerker(
    private val opslag: EenmaligeOpslag,
    private val register: OidcSessieRegister,
    private val sessies: ReactiveSessionRepository<*>,
) {
    /**
     * Geeft het aantal beëindigde sessies, of een [LogoutTokenFout] bij een herhaald `jti`. De tombstone blijft [tombstoneTtl] staan: de
     * absolute sessieduur van de tenant.
     */
    fun verwerk(
        token: GeldigLogoutToken,
        tombstoneTtl: Duration,
    ): Mono<Long> {
        val jtiSleutel = "nlp:logout-jti:${token.oin}:${token.jti}"
        return opslag.lees(jtiSleutel).hasElement().flatMap { gezien ->
            if (gezien) {
                Mono.error(LogoutTokenFout(Reden.LOGOUT_TOKEN_REPLAY, token.subject?.let { Actor(token.issuer, it) }))
            } else {
                register
                    .markeerBeeindigd(token.oin, token.sid, tombstoneTtl)
                    .thenMany(register.neem(token.oin, token.sid))
                    .flatMap { id -> beeindig(token.oin, id) }
                    .count()
                    .flatMap { aantal -> opslag.zetAlsNieuw(jtiSleutel, "1", JTI_TTL).thenReturn(aantal) }
            }
        }
    }

    private fun beeindig(
        oin: String,
        id: String,
    ): Mono<Boolean> =
        sessies
            .findById(id)
            .filter { it.getAttribute<String>(SessieAttributen.TENANT) == oin }
            .flatMap { sessies.deleteById(id).thenReturn(true) }

    companion object {
        /** Langer dan [LogoutTokenValidator.MAX_LEEFTIJD] plus de scheefloop: daarna weigert de validatie het token al. */
        val JTI_TTL: Duration = Duration.ofMinutes(10)
    }
}

/**
 * Het back-channel-logout-endpoint (`POST`, formulier met `logout_token`). De host bepaalt de tenant, dus elke tenant heeft zijn
 * eigen logout-URI. Een geldig token geeft 200, alles wat niet voldoet 400 zonder uitleg (en een securityevent met een vaste reden). Het
 * endpoint staat buiten CSRF en de Origin-regel ([BffUitzonderingen]): de IdP is geen browser en het token is de authenticatie.
 *
 * Het endpoint is ongeauthenticeerd en elk verzoek kan werk kosten (een JWKS-verversing, Redis). Daarom telt een [LogoutLimiet] per tenant en
 * herkomst-IP elk verzoek vóór het formulier wordt gelezen; boven de limiet een 429 en een securityevent.
 */
@ModuleEndpoint(ModuleEndpoint.KERN)
@RestController
class BackchannelLogoutController(
    private val tenants: TenantDirectory,
    private val validator: LogoutTokenValidator,
    private val verwerker: BackchannelLogoutVerwerker,
    private val gebeurtenissen: Beveiligingsgebeurtenissen,
    private val limiet: LogoutLimiet,
    private val herkomst: HerkomstIp,
) {
    @PostMapping(BffNamen.BACKCHANNEL_LOGOUT)
    fun logout(exchange: ServerWebExchange): Mono<ResponseEntity<Void>> =
        TenantContext.currentMono().flatMap { oin ->
            val tenant = tenants.forOin(oin) ?: return@flatMap antwoord(HttpStatus.NOT_FOUND)
            limiet.beoordeel(oin.value, herkomst.van(exchange.request)).flatMap { uitkomst ->
                if (uitkomst == LimietUitkomst.TOEGESTAAN) {
                    verwerk(exchange, tenant)
                } else {
                    val reden = if (uitkomst == LimietUitkomst.IP) Reden.LIMIET else Reden.LIMIET_TENANT
                    gebeurtenissen.registreer(Beveiligingsgebeurtenis(GebeurtenisType.LOGOUT_TOKEN_GEWEIGERD, oin.value, null, "geweigerd", reden))
                    antwoord(HttpStatus.TOO_MANY_REQUESTS)
                }
            }
        }

    private fun verwerk(
        exchange: ServerWebExchange,
        tenant: TenantDefinition,
    ): Mono<ResponseEntity<Void>> =
        exchange.formData
            .flatMap { form ->
                val tokens = form["logout_token"].orEmpty()
                if (tokens.size != 1 || tokens[0].length > MAX_TOKEN_LENGTE) {
                    Mono.error(LogoutTokenFout(Reden.LOGOUT_TOKEN_CLAIMS))
                } else {
                    validator.valideer(tenant, tokens[0]).flatMap { geldig ->
                        verwerker.verwerk(geldig, tenant.sessie.absoluut.plus(SessieSecurityContextRepository.TTL_MARGE)).doOnNext {
                            gebeurtenissen.registreer(
                                Beveiligingsgebeurtenis(GebeurtenisType.BACKCHANNEL_LOGOUT, tenant.oin.value, geldig.subject?.let { Actor(geldig.issuer, it) }, "geslaagd"),
                            )
                        }
                    }
                }
            }.then(antwoord(HttpStatus.OK))
            .onErrorResume(LogoutTokenFout::class.java) { fout ->
                gebeurtenissen.registreer(Beveiligingsgebeurtenis(GebeurtenisType.LOGOUT_TOKEN_GEWEIGERD, tenant.oin.value, fout.actor, "geweigerd", fout.reden))
                antwoord(HttpStatus.BAD_REQUEST)
            }

    private fun antwoord(status: HttpStatus): Mono<ResponseEntity<Void>> = Mono.just(ResponseEntity.status(status).cacheControl(CacheControl.noStore()).build())

    private companion object {
        const val MAX_TOKEN_LENGTE = 8192
    }
}