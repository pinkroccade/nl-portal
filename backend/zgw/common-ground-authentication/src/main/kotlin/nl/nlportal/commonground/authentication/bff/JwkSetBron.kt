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

import com.nimbusds.jose.jwk.JWK
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.KeyType
import com.nimbusds.jose.jwk.KeyUse
import com.nimbusds.jwt.SignedJWT
import io.github.oshai.kotlinlogging.KotlinLogging
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers
import java.net.URI
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.function.Function

/**
 * De sleutelbron voor de handtekening van een logout-token: de JWKS van de realm, in een cache met een cooldown (#551).
 *
 * Het endpoint is ongeauthenticeerd. Springs `withJwkSetUri` haalt de JWKS opnieuw op zodra een token een `kid` draagt die niet in de
 * cache staat, dus een aanvaller kon met willekeurige `kid`'s de realm laten bestoken. Hier geldt:
 *
 *  - de JWKS wordt opgehaald bij het eerste gebruik en daarna hooguit eens per [cooldown], of een poging nu gelukt is of niet;
 *  - een `kid` die niet in de cache staat leidt binnen de cooldown tot niets (geen sleutel, dus het token wordt geweigerd) en dus niet
 *    tot een ophaalverzoek; na de cooldown mag één token een verversing uitlokken (een sleutelrotatie van de realm wordt zo binnen
 *    de cooldown opgepikt, en een niet meer gepubliceerde sleutel verdwijnt uit de cache);
 *  - een cache die ouder is dan [maxLeeftijd] wordt ververst voordat hij wordt gebruikt, ook als de `kid` er wel in staat;
 *  - het ophalen is begrensd in tijd en grootte en gaat via een aparte thread, nooit op de event loop.
 *
 * De selectie op `kid` en sleuteltype is strikt; het algoritme beperkt de decoder zelf.
 */
class JwkSetBron(
    private val jwkSetUri: String,
    private val clock: Clock,
    private val cooldown: Duration = STANDAARD_COOLDOWN,
    private val maxLeeftijd: Duration = STANDAARD_MAX_LEEFTIJD,
    private val ophalen: (String) -> JWKSet = ::haalOp,
) : Function<SignedJWT, Flux<JWK>> {
    private class Cache(
        val set: JWKSet?,
        val opgehaald: Instant?,
        val geprobeerd: Instant,
    )

    private var cache: Cache? = null

    override fun apply(jwt: SignedJWT): Flux<JWK> =
        Mono
            .fromCallable { kies(jwt.header.keyID, jwt.header.algorithm) }
            .subscribeOn(Schedulers.boundedElastic())
            .flatMapMany { Flux.fromIterable(it) }

    @Synchronized
    private fun kies(
        kid: String?,
        algoritme: com.nimbusds.jose.JWSAlgorithm,
    ): List<JWK> {
        val nu = clock.instant()
        var huidig = cache
        if (huidig?.set == null || verouderd(huidig, nu)) huidig = verversMagEn(huidig, nu)
        var keuze = selecteer(huidig?.set, kid, algoritme)
        if (keuze.isEmpty() && kid != null) {
            // Een onbekende kid: alleen na de cooldown mag dat een verversing kosten.
            huidig = verversMagEn(huidig, nu)
            keuze = selecteer(huidig?.set, kid, algoritme)
        }
        return keuze
    }

    private fun verouderd(
        huidig: Cache,
        nu: Instant,
    ) = huidig.opgehaald == null || !nu.isBefore(huidig.opgehaald.plus(maxLeeftijd))

    /** Haalt de JWKS op als de cooldown sinds de laatste poging voorbij is; anders blijft de cache zoals hij is. */
    private fun verversMagEn(
        huidig: Cache?,
        nu: Instant,
    ): Cache? {
        if (huidig != null && nu.isBefore(huidig.geprobeerd.plus(cooldown))) return huidig
        val nieuw =
            try {
                Cache(ophalen(jwkSetUri), nu, nu)
            } catch (e: Exception) {
                // De fout bevat de URL of een deel van het antwoord niet in de log: alleen de soort.
                logger.warn { "Logout-JWKS ophalen mislukt (${e.javaClass.simpleName}); volgende poging na de cooldown" }
                Cache(huidig?.set, huidig?.opgehaald, nu)
            }
        cache = nieuw
        return nieuw
    }

    private fun selecteer(
        set: JWKSet?,
        kid: String?,
        algoritme: com.nimbusds.jose.JWSAlgorithm,
    ): List<JWK> {
        val type = KeyType.forAlgorithm(algoritme)
        return set
            ?.keys
            .orEmpty()
            .filter { it.keyType == type && (it.keyUse == null || it.keyUse == KeyUse.SIGNATURE) && (kid == null || it.keyID == kid) }
    }

    companion object {
        private val logger = KotlinLogging.logger {}

        val STANDAARD_COOLDOWN: Duration = Duration.ofSeconds(60)
        val STANDAARD_MAX_LEEFTIJD: Duration = Duration.ofMinutes(10)

        private const val VERBIND_TIMEOUT_MS = 2_000
        private const val LEES_TIMEOUT_MS = 3_000
        private const val MAX_BYTES = 128 * 1024

        private fun haalOp(uri: String): JWKSet = JWKSet.load(URI.create(uri).toURL(), VERBIND_TIMEOUT_MS, LEES_TIMEOUT_MS, MAX_BYTES)
    }
}