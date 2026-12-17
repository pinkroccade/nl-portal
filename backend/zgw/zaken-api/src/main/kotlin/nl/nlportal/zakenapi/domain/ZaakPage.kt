/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.zakenapi.domain

import nl.nlportal.core.koppeling.ResultPage
import nl.nlportal.core.koppeling.gebruikerPagineert
import nl.nlportal.graphql.Page

/**
 * Een pagina van de samengestelde zakenlijst. [ontbrekendeBronnen] is leeg als elke bron antwoordde; anders is de lijst mogelijk onvolledig
 * en mag een lege [content] nooit als "geen zaken" worden gelezen (ZB-F1).
 *
 * [afgekapt] zegt dat de bronnen (mogelijk) meer zaken hebben dan de inwoner kan zien: het totaal komt boven `maxAantal`, of een bron geeft
 * niet te bewijzen dat dit alles is. Wat getoond wordt klopt dan, maar het is niet de volledige lijst; een lege [content] is ook dan geen "geen zaken".
 *
 * [totalElements] is bij de samengestelde lijst een bovengrens: een bron telt wat het bereikfilter nog weghaalt op pagina's die niet gelezen
 * zijn, dus het werkelijke aantal kan lager zijn, en het telt alleen bronnen die antwoordden. Het is exact zolang de bron(nen) volledig gelezen zijn.
 */
class ZaakPage(
    number: Int,
    size: Int,
    content: List<Zaak>,
    totalElements: Int,
    val ontbrekendeBronnen: List<OntbrekendeBron> = emptyList(),
    val afgekapt: Boolean = false,
) : Page<Zaak>(number, size, content, totalElements) {
    companion object {
        fun fromResultPage(
            pageNumber: Int,
            pageSize: Int,
            resultPage: ResultPage<Zaak>,
        ): ZaakPage {
            val zaken = resultPage.gebruikerPagineert().map { it }

            return ZaakPage(
                number = pageNumber,
                size = pageSize,
                content = zaken,
                totalElements = resultPage.count,
            )
        }
    }
}