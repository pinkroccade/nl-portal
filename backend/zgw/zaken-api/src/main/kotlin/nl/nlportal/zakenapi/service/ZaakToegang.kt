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
import nl.nlportal.core.koppeling.ResultPage
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.zakenapi.client.request.SearchZaken
import nl.nlportal.zakenapi.domain.Zaak

/**
 * De ene plek die beslist of een inwoner of bedrijf een zaak van één zaakbron mag zien: voor de lijst, het detail en de
 * documentdownload (#1111). Aanroepers stellen zelf geen bereik, rolquery of uitsluiting in; ze vragen het hier. Een instantie hoort
 * bij één bron: bereik (`Bereik.voorBron`), uitgesloten zaaktypen en bronorganisatie zijn die van die bron (ZB-M1, ZB-M5, ZB-Z6).
 *
 * Het bereik is een doorsnede: het machtigingsbereik en de gevraagde zaaktypen beperken elkaar, ze vervangen elkaar nooit. Een
 * lege doorsnede geeft geen zaken en geen aanroep naar de bron. Een weigering is een [nl.nlportal.core.koppeling.GeenToegangException]: vast, zonder BSN,
 * KvK-nummer of zaakgegevens, en dezelfde voor een zaak zonder rol, buiten het bereik of van een uitgesloten zaaktype.
 */
interface ZaakToegang {
    /**
     * Het zoekverzoek voor de zaken van [authentication], of `null` als niets toegestaan is. [gevraagdeZaaktypen] is `null` zonder
     * zaaktypefilter; een lege verzameling vraagt om niets en geeft dus `null`.
     */
    suspend fun lijst(
        authentication: PortalAuthentication,
        gevraagdeZaaktypen: Collection<UUID>? = null,
    ): SearchZaken?

    /**
     * Haalt uit een antwoord van de bron de zaken weg die de bron niet zelf heeft uitgesloten of buiten het bereik liet (verdediging in
     * de diepte: een bron kan een filter negeren, ZB-M3); het aantal volgt mee. Een zaaktype-URL zonder herkenbare UUID geldt als niet
     * toegestaan.
     */
    suspend fun filter(
        resultaat: ResultPage<Zaak>,
        authentication: PortalAuthentication,
    ): ResultPage<Zaak>

    /** De zaak voor het detail of de download; een weigering is een `GeenToegangException`. */
    suspend fun zaak(
        zaakId: UUID,
        authentication: PortalAuthentication,
    ): Zaak
}