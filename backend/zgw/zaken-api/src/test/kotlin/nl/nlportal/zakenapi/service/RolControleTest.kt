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
package nl.nlportal.zakenapi.service

import java.util.UUID
import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.zakenapi.domain.ZaakRol
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Het criterium van het rol-nafilter (ZB-Z4): één rol draagt omschrijving én identificatie; bij twijfel geen toegang. */
class RolControleTest {
    private val burger = JwtBuilder().vertegenwoordigdeBsn("999993653").buildAuthentication()
    private val bedrijf = JwtBuilder().vertegenwoordigdeKvk("12345678").buildAuthentication()
    private val vestiging = JwtBuilder().vestigingsNummerKvk("12345678", "000012345678").buildAuthentication()

    private fun rol(
        omschrijving: String?,
        vararg identificatie: Pair<String, Any?>,
    ) = ZaakRol(UUID.randomUUID(), "z", omschrijving, identificatie.toMap())

    @Test
    fun `een burger met een initiatorrol op het eigen BSN krijgt toegang`() {
        assertThat(RolControle.dekt(listOf(rol("initiator", "inpBsn" to "999993653")), burger, false)).isTrue()
    }

    @Test
    fun `BSN en omschrijving op twee verschillende rollen geven geen toegang`() {
        val rollen = listOf(rol("initiator", "inpBsn" to "111111110"), rol("belanghebbende", "inpBsn" to "999993653"))

        assertThat(RolControle.dekt(rollen, burger, false)).isFalse()
    }

    @Test
    fun `een ander BSN, een ontbrekende identificatie en geen rollen geven geen toegang`() {
        assertThat(RolControle.dekt(listOf(rol("initiator", "inpBsn" to "111111110")), burger, false)).isFalse()
        assertThat(RolControle.dekt(listOf(ZaakRol(UUID.randomUUID(), "z", "initiator", null)), burger, false)).isFalse()
        assertThat(RolControle.dekt(listOf(rol("initiator", "inpBsn" to "")), burger, false)).isFalse()
        assertThat(RolControle.dekt(emptyList(), burger, false)).isFalse()
    }

    @Test
    fun `de identificatie mag plat of onder een typesleutel staan`() {
        assertThat(RolControle.dekt(listOf(rol("Initiator", "natuurlijkPersoon" to mapOf("inpBsn" to "999993653"))), burger, false)).isTrue()
    }

    @Test
    fun `een bedrijf matcht op annIdentificatie, of met de vlag op kvkNummer`() {
        val ann = listOf(rol("initiator", "annIdentificatie" to "12345678"))
        val kvk = listOf(rol("initiator", "kvkNummer" to "12345678"))

        assertThat(RolControle.dekt(ann, bedrijf, false)).isTrue()
        assertThat(RolControle.dekt(kvk, bedrijf, false)).isFalse()
        assertThat(RolControle.dekt(kvk, bedrijf, true)).isTrue()
        assertThat(RolControle.dekt(ann, bedrijf, true)).isFalse()
    }

    @Test
    fun `een vestiging vraagt kvkNummer en vestigingsnummer op dezelfde rol`() {
        val goed = listOf(rol("initiator", "kvkNummer" to "12345678", "vestigingsNummer" to "000012345678"))
        val andereVestiging = listOf(rol("initiator", "kvkNummer" to "12345678", "vestigingsNummer" to "000099999999"))
        val gesplitst = listOf(rol("initiator", "kvkNummer" to "12345678"), rol("initiator", "vestigingsNummer" to "000012345678"))

        assertThat(RolControle.dekt(goed, vestiging, false)).isTrue()
        assertThat(RolControle.dekt(andereVestiging, vestiging, false)).isFalse()
        assertThat(RolControle.dekt(gesplitst, vestiging, false)).isFalse()
    }

    @Test
    fun `een burger krijgt geen toegang op een rol van een bedrijf met dezelfde waarde`() {
        assertThat(RolControle.dekt(listOf(rol("initiator", "annIdentificatie" to "999993653")), burger, false)).isFalse()
    }
}