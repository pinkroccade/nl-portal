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

import com.nimbusds.jose.util.DefaultResourceRetriever
import nl.nlportal.core.tenancy.Oin
import org.slf4j.LoggerFactory
import org.springframework.security.oauth2.client.registration.ClientRegistration
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.util.UriComponentsBuilder
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers
import java.io.IOException
import java.net.URI

/** Wat er gebeurde met de IdP-sessie bij het begin van een login. */
enum class BeeindigUitkomst {
    /** Er is geen portaalsessie en dus geen `id_token_hint`: er is niets te beëindigen en de login gaat door. */
    GEEN_SESSIE,

    /** De IdP bevestigde de logout (2xx of een redirect). */
    BEEINDIGD,

    /**
     * Het beeindigen is niet bewezen: de IdP was niet bereikbaar, te traag, gaf een 5xx, of weigerde de hint (4xx). Keycloak 26.8.2 geeft een
     * 400 bij een hint die niet klopt (rommel, ongeldige handtekening, andere client) zonder de sessie te beeindigen; de sessie kan dan
     * nog bestaan en het oude niveau of BSN laten staan. De login mag niet doorgaan (fail closed). Een verlopen hint en een al beeindigde
     * sessie geven wel 200.
     */
    MISLUKT,
}

/**
 * Beëindigt vóór elke nieuwe login de IdP-sessie van de eerdere login (ADR 0034): OIDC `end_session` met `id_token_hint`,
 * server-naar-server. De ingebouwde Keycloak-mapper zet een sessienotitie (`acr`, BSN) alleen als de claim aanwezig is; zonder
 * logout houdt een hergebruikte Keycloak-sessie de waarde van de eerdere login. De portaalsessie zelf blijft staan: de login kan nog
 * mislukken, en de callback vervangt haar bij succes.
 *
 * De hint is het ID-token van de portaalsessie (versleuteld bewaard). Zonder portaalsessie (verlopen, nooit ingelogd) is er geen
 * hint en doet deze klasse niets; een Keycloak-sessie die dan nog bestaat, valt buiten bereik van de BFF (zie ADR 0034).
 */
class SessieBeeindiger(
    private val registraties: TenantClientRegistraties,
    private val versleuteling: SessieVersleuteling,
    /** Stuurt de `GET` en geeft de HTTP-status terug; een netwerkfout of time-out is een [IOException]. Een test vervangt hem. */
    private val verstuur: (URI) -> Int = Companion::haalOp,
) {
    fun beeindig(
        exchange: ServerWebExchange,
        oin: Oin,
    ): Mono<BeeindigUitkomst> =
        exchange.session.flatMap { session ->
            val idToken = versleuteling.lees(session, oin.value)?.idToken
            if (idToken == null) Mono.just(BeeindigUitkomst.GEEN_SESSIE) else stuur(registraties.voor(oin), idToken)
        }

    private fun stuur(
        registratie: ClientRegistration,
        idToken: String,
    ): Mono<BeeindigUitkomst> {
        val eindpunt = eindpunt(registratie)
        if (eindpunt == null) {
            log.warn("Geen bruikbaar end_session-eindpunt voor tenant {}", registratie.registrationId)
            return Mono.just(BeeindigUitkomst.MISLUKT)
        }
        val uri =
            UriComponentsBuilder
                .fromUriString(eindpunt)
                .queryParam("id_token_hint", idToken)
                .queryParam("client_id", registratie.clientId)
                .encode()
                .build()
                .toUri()
        return Mono
            .fromCallable { uitkomst(verstuur(uri)) }
            .subscribeOn(Schedulers.boundedElastic())
            .onErrorResume { fout ->
                // Alleen het type: een foutbericht kan de URL (en dus de hint) bevatten.
                log.warn("end_session voor tenant {} mislukt: {}", registratie.registrationId, fout.javaClass.simpleName)
                Mono.just(BeeindigUitkomst.MISLUKT)
            }
    }

    private fun uitkomst(status: Int) =
        when (status) {
            in 200..399 -> BeeindigUitkomst.BEEINDIGD
            else -> BeeindigUitkomst.MISLUKT
        }

    /** Het interne adres voor server-naar-server (anders het publieke eindpunt), alleen als het een absolute http(s)-URL is. */
    private fun eindpunt(registratie: ClientRegistration): String? =
        listOf(INTERN, PUBLIEK)
            .firstNotNullOfOrNull {
                registratie.providerDetails.configurationMetadata[it]
                    ?.toString()
                    ?.trim()
            }?.takeIf { runCatching { URI.create(it) }.getOrNull()?.let { u -> u.scheme in setOf("http", "https") && !u.host.isNullOrBlank() } == true }

    companion object {
        const val PUBLIEK = "end_session_endpoint"
        const val INTERN = "end_session_endpoint_intern"
        private const val VERBIND_TIMEOUT_MS = 2_000
        private const val LEES_TIMEOUT_MS = 3_000
        private const val MAX_BYTES = 64 * 1024
        private val HTTP_STATUS = Regex("^HTTP (\\d{3})")

        /**
         * Zoals [JwkSetBron]: Nimbus haalt de URL op met een begrensde tijd en grootte en volgt geen redirects; een status buiten 2xx meldt hij als
         * `IOException("HTTP <status>: ...")`, waaruit we de status lezen. Een andere fout (netwerk, time-out) blijft een [IOException].
         */
        fun haalOp(uri: URI): Int =
            try {
                DefaultResourceRetriever(VERBIND_TIMEOUT_MS, LEES_TIMEOUT_MS, MAX_BYTES).retrieveResource(uri.toURL())
                200
            } catch (e: IOException) {
                HTTP_STATUS
                    .find(e.message.orEmpty())
                    ?.groupValues
                    ?.get(1)
                    ?.toInt() ?: throw e
            }

        private val log = LoggerFactory.getLogger(SessieBeeindiger::class.java)
    }
}