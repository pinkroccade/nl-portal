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

import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Versleutelt de identiteit in de sessie met AES-256-GCM (ADR 0022, restrisico BSN in Redis; #796). Elke versleuteling krijgt een
 * willekeurige nonce van 96 bit; de aanvullende geauthenticeerde data (AAD) is het sessie-ID plus de OIN van de tenant, zodat een
 * waarde niet naar een andere sessie of tenant te verplaatsen is. De uitvoer is base64url van `versie (1 byte) | nonce | ciphertext+tag`;
 * de versiebyte maakt een latere sleutelrotatie mogelijk zonder het formaat te wijzigen.
 *
 * [ontsleutel] geeft null bij elke fout (onbekende versie, afgekapt, andere sleutel, sessie of tenant, gemanipuleerd): de aanroeper
 * behandelt dat als "geen sessie". Er komt nooit een waarde of sleutel in een melding.
 */
class SessieVersleuteling(
    sleutel: ByteArray,
) {
    private val sleutel = SecretKeySpec(sleutel.also { require(it.size == SLEUTEL_BYTES) { "De sessiesleutel moet 256 bit zijn" } }, "AES")
    private val random = SecureRandom()

    fun versleutel(
        klaartekst: String,
        sessieId: String,
        oin: String,
    ): String {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATIE).apply { init(Cipher.ENCRYPT_MODE, sleutel, GCMParameterSpec(TAG_BITS, nonce)) }
        cipher.updateAAD(aad(sessieId, oin))
        val uitvoer = byteArrayOf(VERSIE) + nonce + cipher.doFinal(klaartekst.toByteArray(Charsets.UTF_8))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(uitvoer)
    }

    fun ontsleutel(
        waarde: String,
        sessieId: String,
        oin: String,
    ): String? =
        try {
            val ruw = Base64.getUrlDecoder().decode(waarde)
            if (ruw.size < 1 + NONCE_BYTES + TAG_BITS / 8 || ruw[0] != VERSIE) {
                null
            } else {
                val cipher = Cipher.getInstance(TRANSFORMATIE).apply { init(Cipher.DECRYPT_MODE, sleutel, GCMParameterSpec(TAG_BITS, ruw.copyOfRange(1, 1 + NONCE_BYTES))) }
                cipher.updateAAD(aad(sessieId, oin))
                String(cipher.doFinal(ruw, 1 + NONCE_BYTES, ruw.size - 1 - NONCE_BYTES), Charsets.UTF_8)
            }
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

    /** De identiteit uit het attribuut [SessieAttributen.IDENTITEIT] van [session], of null als die er niet is of niet te ontsleutelen of te lezen valt (fail closed). */
    fun lees(
        session: org.springframework.web.server.WebSession,
        oin: String,
    ): OpgeslagenIdentiteit? =
        session
            .getAttribute<String>(SessieAttributen.IDENTITEIT)
            ?.let { ontsleutel(it, session.id, oin) }
            ?.let { OpgeslagenIdentiteit.parse(it) }

    /** Sessie-ID en OIN met een scheidingsteken dat in geen van beide voorkomt (base64url en cijfers). */
    private fun aad(
        sessieId: String,
        oin: String,
    ) = "$sessieId|$oin".toByteArray(Charsets.UTF_8)

    companion object {
        const val SLEUTEL_BYTES = 32

        /**
         * De cipher uit de geconfigureerde sleutel (base64, 32 byte). Ontbreekt hij, dan een willekeurige sleutel als [ontwikkeling], anders
         * een [IllegalStateException]; een ongeldige sleutel weigert altijd. De melding noemt nooit sleuteldelen.
         */
        fun uitConfiguratie(
            base64: String?,
            ontwikkeling: Boolean,
        ): SessieVersleuteling {
            if (base64.isNullOrBlank()) {
                check(ontwikkeling) { "nl-portal.authentication.bff.sessie-sleutel ontbreekt: buiten ontwikkeling is een sessiesleutel verplicht" }
                return SessieVersleuteling(ByteArray(SLEUTEL_BYTES).also(SecureRandom()::nextBytes))
            }
            val sleutel = runCatching { Base64.getDecoder().decode(base64.trim()) }.getOrNull()
            check(sleutel != null && sleutel.size == SLEUTEL_BYTES) { "nl-portal.authentication.bff.sessie-sleutel is geen base64-waarde van 32 byte" }
            return SessieVersleuteling(sleutel)
        }

        private const val VERSIE: Byte = 1
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
        private const val TRANSFORMATIE = "AES/GCM/NoPadding"
    }
}