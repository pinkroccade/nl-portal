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

import nl.nlportal.core.tenancy.Betrouwbaarheidsniveau
import nl.nlportal.core.tenancy.Inlogmiddel
import nl.nlportal.core.tenancy.TenantContext
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.portal.authentication.domain.Gebruiker
import nl.nlportal.portal.authentication.domain.Identiteit
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.domain.Soort
import nl.nlportal.portal.authentication.domain.Vertegenwoordigde
import org.springframework.security.core.Authentication
import org.springframework.security.core.authority.AuthorityUtils
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.core.context.SecurityContext
import org.springframework.security.core.context.SecurityContextImpl
import org.springframework.security.web.server.context.ServerSecurityContextRepository
import org.springframework.session.SessionIdGenerator
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebSession
import reactor.core.publisher.Mono
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.jacksonMapperBuilder
import tools.jackson.module.kotlin.readValue
import java.security.SecureRandom
import java.time.Clock
import java.time.Duration
import java.util.Base64

/** Wat de authenticatie meedraagt naast de identiteit: het ID-token voor `id_token_hint` bij het uitloggen. Alleen de BFF leest het. */
data class SessieDetails(
    val idToken: String,
) {
    override fun toString() = "SessieDetails(idToken=***)"
}

/** 256 bit uit een `SecureRandom`, base64url; Spring Session gebruikt standaard een UUID (122 bit, waarvan 6 vast). */
class SecureSessionIdGenerator : SessionIdGenerator {
    private val random = SecureRandom()

    override fun generate(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
}

/**
 * Wat er in de sessie staat: alleen de afgeleide identiteit en het ID-token, als JSON met een vaste vorm (geen Java-serialisatie van
 * een `OidcUser`, ASVS 1.5.2). Geen access- of refreshtoken.
 */
data class OpgeslagenIdentiteit(
    val issuer: String,
    val subject: String,
    val inlogmiddel: String,
    val niveau: String,
    val soort: String,
    val nummer: String,
    val vestiging: String?,
    val idToken: String,
) {
    override fun toString() = "OpgeslagenIdentiteit(issuer=$issuer)"

    fun naarAuthentication(): PortalAuthentication {
        val middel = Inlogmiddel.entries.first { it.waarde == inlogmiddel }
        val niveau = Betrouwbaarheidsniveau.entries.first { it.waarde == niveau }
        val vertegenwoordigde =
            when (Soort.entries.first { it.code == soort }) {
                Soort.BSN -> Vertegenwoordigde.Burger(nummer)
                Soort.KVK -> Vertegenwoordigde.Bedrijf(nummer, vestiging)
            }
        return PortalAuthentication(Identiteit(Gebruiker(issuer, subject, middel, niveau), vertegenwoordigde), AuthorityUtils.NO_AUTHORITIES)
            .also { it.details = SessieDetails(idToken) }
    }

    companion object {
        private val mapper: JsonMapper = jacksonMapperBuilder().build()

        fun van(authentication: PortalAuthentication): OpgeslagenIdentiteit? {
            val details = authentication.details as? SessieDetails ?: return null
            val i = authentication.identiteit
            return OpgeslagenIdentiteit(
                issuer = i.gebruiker.issuer,
                subject = i.gebruiker.subject,
                inlogmiddel = i.gebruiker.inlogmiddel.waarde,
                niveau = i.gebruiker.niveau.waarde,
                soort = i.vertegenwoordigde.soort.code,
                nummer = i.vertegenwoordigde.identificatie,
                vestiging = (i.vertegenwoordigde as? Vertegenwoordigde.Bedrijf)?.vestigingsnummer,
                idToken = details.idToken,
            )
        }

        fun parse(json: String): OpgeslagenIdentiteit? =
            try {
                mapper.readValue<OpgeslagenIdentiteit>(json)
            } catch (e: tools.jackson.core.JacksonException) {
                null
            }

        fun serialiseer(identiteit: OpgeslagenIdentiteit): String = mapper.writeValueAsString(identiteit)
    }
}

/** De sleutels van de sessieattributen. Alleen tekst en getallen: een sessie die iets anders bevat is niet van ons. */
object SessieAttributen {
    const val IDENTITEIT = "nlp.identiteit"
    const val TENANT = "nlp.tenant"
    const val AANGEMAAKT = "nlp.aangemaakt"
    const val LAATSTE_ACTIVITEIT = "nlp.laatsteActiviteit"

    /** De `sid` van de IdP-sessie waaruit deze portaalsessie is ontstaan (afwezig als de IdP er geen meestuurt); de sessiebewaking toetst hem tegen de tombstone van een back-channel logout. */
    const val SID = "nlp.sid"
}

/**
 * Bewaart de [SecurityContext] in de sessie, maar alleen als afgeleide identiteit plus het ID-token. Bij opslaan krijgt de sessie
 * een nieuw ID (session fixation, ASVS 7.2.3), met de tenant als gecontroleerd attribuut en de tijdstippen voor de
 * inactiviteits- en absolute timeout.
 */
class SessieSecurityContextRepository(
    private val clock: Clock,
    private val tenants: TenantDirectory,
    private val register: OidcSessieRegister,
    private val gebeurtenissen: Beveiligingsgebeurtenissen,
    private val versleuteling: SessieVersleuteling,
) : ServerSecurityContextRepository {
    override fun save(
        exchange: ServerWebExchange,
        context: SecurityContext?,
    ): Mono<Void> {
        // Uitloggen en een lege context (`save(null)`) wissen niets: de [UitlogHandler] heeft het ID-token nog nodig en beëindigt de sessie.
        val authentication = naarPortal(context?.authentication)
        return exchange.session.flatMap { session ->
            if (authentication == null) {
                Mono.empty()
            } else {
                val opgeslagen = OpgeslagenIdentiteit.van(authentication) ?: error("Een authenticatie zonder ID-token kan niet in de sessie")
                TenantContext.currentMono().flatMap { oin ->
                    val tenant = tenants.forOin(oin) ?: error("Onbekende tenant bij het opslaan van de sessie")
                    val sid = sid(context?.authentication)
                    wis(session)
                    session
                        .changeSessionId()
                        .then(
                            Mono.fromRunnable {
                                val nu = clock.instant().toEpochMilli()
                                session.attributes[SessieAttributen.IDENTITEIT] = versleuteling.versleutel(OpgeslagenIdentiteit.serialiseer(opgeslagen), session.id, oin.value)
                                session.attributes[SessieAttributen.TENANT] = oin.value
                                session.attributes[SessieAttributen.AANGEMAAKT] = nu
                                session.attributes[SessieAttributen.LAATSTE_ACTIVITEIT] = nu
                                sid?.let { session.attributes[SessieAttributen.SID] = it }
                                // TTL van de sessiestore als vangnet; de bewaking handhaaft de exacte tijden
                                session.maxIdleTime = tenant.sessie.inactiviteit.plus(TTL_MARGE)
                            },
                        ).then(
                            // Het OIDC-sessieregister: een back-channel logout noemt alleen de `sid` van de IdP-sessie en vindt zo deze portaalsessie.
                            Mono.defer { registreer(oin.value, sid, session.id, tenant.sessie.absoluut.plus(TTL_MARGE)) },
                        ).then(
                            // Race met een back-channel logout: is de `sid` al beëindigd (de logout leegde het register vóór deze sessie erin kwam), dan overleeft deze sessie niet.
                            Mono.defer { toetsTombstone(oin.value, sid, opgeslagen, session) },
                        )
                }
            }
        }
    }

    /** Een identiteit die niet te ontsleutelen is (andere sessie of tenant, gemanipuleerd, onleesbaar) geldt als geen sessie. */
    override fun load(exchange: ServerWebExchange): Mono<SecurityContext> =
        TenantContext
            .currentMono()
            .flatMap { oin ->
                exchange.session.flatMap { session ->
                    val authentication = versleuteling.lees(session, oin.value)?.runCatching { naarAuthentication() }?.getOrNull()
                    if (authentication == null) Mono.empty() else Mono.just<SecurityContext>(SecurityContextImpl(authentication))
                }
            }.onErrorResume(TenantContextMissingException::class.java) { Mono.empty() }

    private fun registreer(
        oin: String,
        sid: String?,
        sessieId: String,
        ttl: Duration,
    ): Mono<Void> = if (sid == null) Mono.empty() else register.registreer(oin, sid, sessieId, ttl)

    private fun toetsTombstone(
        oin: String,
        sid: String?,
        identiteit: OpgeslagenIdentiteit,
        session: WebSession,
    ): Mono<Void> =
        if (sid == null) {
            Mono.empty()
        } else {
            register.isBeeindigd(oin, sid).flatMap { beeindigd ->
                if (!beeindigd) {
                    Mono.empty()
                } else {
                    gebeurtenissen.registreer(Beveiligingsgebeurtenis(GebeurtenisType.BACKCHANNEL_LOGOUT, oin, Actor(identiteit.issuer, identiteit.subject), "geweigerd", Reden.BACKCHANNEL))
                    wis(session)
                    session.invalidate()
                }
            }
        }

    /** De `sid` van het ID-token van de login (de IdP-sessie); er is er geen als de IdP hem niet meestuurt, en dan is er geen back-channel logout. */
    private fun sid(authentication: Authentication?): String? = ((authentication as? OAuth2AuthenticationToken)?.principal as? BffOidcUser)?.idToken?.getClaimAsString("sid")?.takeIf { it.isNotBlank() }

    /** De callback levert een `OAuth2AuthenticationToken` met een [BffOidcUser]; daarna werkt alleen de [PortalAuthentication]. */
    private fun naarPortal(authentication: Authentication?): PortalAuthentication? =
        when (authentication) {
            is PortalAuthentication -> {
                authentication
            }

            is OAuth2AuthenticationToken -> {
                (authentication.principal as? BffOidcUser)?.let { user ->
                    PortalAuthentication(user.identiteit, AuthorityUtils.NO_AUTHORITIES).also { it.details = SessieDetails(user.idToken.tokenValue) }
                }
            }

            else -> {
                null
            }
        }

    private fun wis(session: WebSession) {
        listOf(SessieAttributen.IDENTITEIT, SessieAttributen.TENANT, SessieAttributen.AANGEMAAKT, SessieAttributen.LAATSTE_ACTIVITEIT, SessieAttributen.SID).forEach { session.attributes.remove(it) }
    }

    companion object {
        val TTL_MARGE: Duration = Duration.ofMinutes(2)
    }
}