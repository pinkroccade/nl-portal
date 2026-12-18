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

import nl.nlportal.catalogiapi.client.CatalogiApiClient
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.documentenapi.client.DocumentenApiClient
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.zakenapi.client.ZakenApiClient
import nl.nlportal.zakenapi.client.ZakenConfiguratie
import nl.nlportal.zakenapi.domain.BronGebonden
import nl.nlportal.zakenapi.domain.BronSleutel
import nl.nlportal.zakenapi.domain.ZaakReferentie
import nl.nlportal.zgw.objectenapi.service.ObjectenApiService
import java.util.UUID

/**
 * De zaakbronnen van de huidige tenant (`modules.zaken.bronnen`): de ene plek waar een bronsleutel wordt opgelost. De sleutel wordt
 * alleen opgezocht in de configuratie van de tenant uit de coroutinecontext; een onbekende sleutel, ook die van een andere tenant,
 * weigert zonder enige aanroep en met dezelfde `GeenToegangException` als geen toegang (ZB-Z2). Er wordt niets per tenant bewaard.
 */
class ZaakBronnen(
    private val directory: TenantDirectory,
    private val register: KoppelingRegister,
    private val catalogi: CatalogiApiClient,
    private val documentenApiService: DocumentenApiService,
    private val documentenApiClient: DocumentenApiClient,
    private val objectenApiService: ObjectenApiService,
    private val machtigingsbereik: Machtigingsbereik,
    /**
     * De cache voor catalogusobjecten, door de aanroeper gegeven: er is er één, voor alle bronnen en tenants, en haar sleutel scheidt ze
     * (tenant, bron, soort, URL; ZB-C1). Een default zou stil een tweede, ongedeelde cache kunnen opleveren (ADR 0017).
     */
    private val cache: CatalogusCache,
) {
    /** De bron voor een verwijzing zonder bron: `modules.zaken.hoofdbron`, anders de eerste bron. */
    suspend fun hoofdbron(): ZaakBron = bouw(directory.module<ZakenConfiguratie>().hoofdbronSleutel())

    /** De bron met [sleutel]. Een sleutel die de tenant niet kent weigert. */
    suspend fun bron(sleutel: BronSleutel): ZaakBron {
        if (directory.module<ZakenConfiguratie>().bron(sleutel.waarde) == null) throw GeenToegangException()
        return bouw(sleutel.waarde)
    }

    /** De bron van een ingang (route of GraphQL-argument) die de bron mag weglaten: `null` is dan de hoofdbron. */
    suspend fun bronOfHoofdbron(sleutel: BronSleutel?): ZaakBron = bron(sleutel ?: BronSleutel(directory.module<ZakenConfiguratie>().hoofdbronSleutel()))

    /** De bron van een zaak, status of resultaat dat een bron heeft gelezen; een object zonder bron is een programmeerfout, nooit de hoofdbron. */
    suspend fun vanBron(gelezen: BronGebonden<*>): ZaakBron = bron(gelezen.vereisteBron)

    /** De verwijzing naar de zaak [uuid] in [bron]; zonder bron geldt de hoofdbron. De sleutel wordt gecontroleerd. */
    suspend fun referentie(
        bron: BronSleutel?,
        uuid: UUID,
    ): ZaakReferentie = ZaakReferentie(bronOfHoofdbron(bron).sleutel, uuid)

    /** De bron die [referentie] noemt. */
    suspend fun bron(referentie: ZaakReferentie): ZaakBron = bron(referentie.bron)

    /** De zakenconfiguratie van de huidige tenant, voor wat bij de samengestelde lijst hoort (de limieten) en niet bij één bron. */
    suspend fun configuratie(): ZakenConfiguratie = directory.module<ZakenConfiguratie>()

    /** Alle bronnen van de tenant, de hoofdbron eerst. */
    suspend fun alle(): List<ZaakBron> {
        val configuratie = configuratie()
        val hoofd = configuratie.hoofdbronSleutel()
        return (listOf(hoofd) + configuratie.bronnen.keys.filter { it != hoofd }).map(::bouw)
    }

    private fun bouw(sleutel: String): ZaakBron {
        val client = ZakenApiClient(register, directory, catalogi, sleutel)
        return ZgwZaakBron(client, documentenApiService, documentenApiClient, objectenApiService, StandaardZaakToegang(client, machtigingsbereik), cache)
    }
}