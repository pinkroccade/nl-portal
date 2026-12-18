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

import nl.nlportal.core.fout.BekendeFout
import nl.nlportal.core.fout.BekendeFoutException

/**
 * De weigeringen van de zakenlijst (een pagina buiten de limiet van de tenant is geen weigering maar `ZaakPage.afgekapt`) met een vaste code en melding, zonder gegevens van de aanvraag of een bron (ZB-D2, ZB-F5).
 */
enum class ZakenFout(
    override val code: String,
    override val melding: String,
) : BekendeFout {
    PAGINERING_ONGELDIG("ZAKEN_PAGINERING_ONGELDIG", "Deze pagina of paginagrootte is niet toegestaan."),
}

/** Een weigering van de zakenlijst; er is bewust geen `cause`. */
class ZakenException(
    override val fout: ZakenFout,
) : BekendeFoutException(fout)