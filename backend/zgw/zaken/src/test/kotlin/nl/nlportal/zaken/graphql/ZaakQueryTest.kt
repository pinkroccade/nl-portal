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
package nl.nlportal.zaken.graphql

import kotlinx.coroutines.runBlocking
import nl.nlportal.besluiten.service.BesluitenService
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.zakenapi.domain.BronSleutel
import nl.nlportal.zakenapi.client.ZaakBronConfiguratie
import nl.nlportal.zakenapi.client.ZaakBronKoppelingen
import nl.nlportal.zakenapi.domain.Zaak
import nl.nlportal.zakenapi.domain.ZaakBronVerwijzing
import nl.nlportal.zakenapi.service.ZaakBron
import nl.nlportal.zakenapi.service.ZaakBronnen
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/** Het zaakdetail per bron (#1100): de route met bronsleutel, het bronlabel voor de inwoner en besluiten die per bron optioneel zijn. */
class ZaakQueryTest {
    private val zaakBronnen: ZaakBronnen = mock()
    private val besluitenService: BesluitenService = mock()
    private val authentication: PortalAuthentication = mock()
    private val query = ZaakQuery(zaakBronnen, besluitenService)
    private val id = UUID.fromString("a1b2c3d4-0000-4000-8000-000000000001")

    private fun zaak(bron: String) =
        Zaak(
            uuid = id,
            url = "https://z.example.nl/zaken/api/v1/zaken/$id",
            identificatie = "Z1",
            omschrijving = "o",
            zaaktype = "https://c.example.nl/zaaktypen/1",
            startdatum = LocalDate.of(2026, 1, 1),
            einddatum = null,
            status = null,
            bron = BronSleutel(bron),
        )

    private fun bron(
        sleutel: String,
        hoofdbron: Boolean,
        besluiten: String? = null,
    ): ZaakBron {
        val bron: ZaakBron = mock()
        runBlocking {
            whenever(bron.sleutel).thenReturn(BronSleutel(sleutel))
            whenever(bron.isHoofdbron()).thenReturn(hoofdbron)
            whenever(bron.configuratie()).thenReturn(
                ZaakBronConfiguratie(
                    label = mapOf("nl" to "vergunningsysteem", "en" to "permit system"),
                    koppelingen = ZaakBronKoppelingen("z", "c", "d", besluiten),
                    zgwVersie = "1.5",
                ),
            )
            whenever(zaakBronnen.vanBron(any())).thenReturn(bron)
        }
        return bron
    }

    @Test
    fun `getZaak met bronsleutel vraagt de zaak bij die bron`() {
        val lees = bron("lees", hoofdbron = false)
        runBlocking {
            whenever(zaakBronnen.bronOfHoofdbron(BronSleutel("lees"))).thenReturn(lees)
            whenever(lees.zaak(id, authentication)).thenReturn(zaak("lees"))
        }

        val zaak = runBlocking { query.getZaak(id, "lees", authentication) }

        assertEquals(BronSleutel("lees"), zaak.bron)
    }

    @Test
    fun `getZaak zonder bron geeft de hoofdbron`() {
        val hoofd = bron("zaken", hoofdbron = true)
        runBlocking {
            whenever(zaakBronnen.bronOfHoofdbron(null)).thenReturn(hoofd)
            whenever(hoofd.zaak(id, authentication)).thenReturn(zaak("zaken"))
        }

        assertEquals(BronSleutel("zaken"), runBlocking { query.getZaak(id, null, authentication) }.bron)
    }

    @Test
    fun `getZaak met een onbekende bronsleutel weigert`() {
        runBlocking { whenever(zaakBronnen.bronOfHoofdbron(BronSleutel("bestaat-niet"))).thenThrow(GeenToegangException()) }

        assertThrows<GeenToegangException> { runBlocking { query.getZaak(id, "bestaat-niet", authentication) } }
    }

    @Test
    fun `het bronveld geeft de sleutel en het label in de taal van de aanvraag, met nl als terugval`() {
        bron("lees", hoofdbron = false)

        assertEquals(ZaakBronVerwijzing("lees", "permit system"), runBlocking { query.bron(zaak("lees"), Locale.ENGLISH) })
        assertEquals(ZaakBronVerwijzing("lees", "vergunningsysteem"), runBlocking { query.bron(zaak("lees"), Locale.GERMAN) })
    }

    @Test
    fun `een leesbron zonder Besluiten-koppeling heeft geen besluiten en geen fout`() {
        bron("lees", hoofdbron = false)

        assertTrue(runBlocking { query.besluiten(zaak("lees")) }.isEmpty())

        runBlocking { verify(besluitenService, never()).getBesluiten(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `een bron met een Besluiten-koppeling leest de besluiten uit die koppeling`() {
        bron("lees", hoofdbron = false, besluiten = "besluiten-lees")
        val zaak = zaak("lees")
        runBlocking { whenever(besluitenService.getBesluiten(null, null, null, zaak.url, "besluiten-lees")).thenReturn(emptyList()) }

        runBlocking { query.besluiten(zaak) }

        runBlocking { verify(besluitenService).getBesluiten(null, null, null, zaak.url, "besluiten-lees") }
    }

    @Test
    fun `de hoofdbron zonder eigen Besluiten-koppeling gebruikt de standaardkoppeling`() {
        bron("zaken", hoofdbron = true)
        val zaak = zaak("zaken")
        runBlocking { whenever(besluitenService.getBesluiten(null, null, null, zaak.url, null)).thenReturn(emptyList()) }

        runBlocking { query.besluiten(zaak) }

        runBlocking { verify(besluitenService).getBesluiten(null, null, null, zaak.url, null) }
    }
}