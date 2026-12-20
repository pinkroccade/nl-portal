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
package nl.nlportal.payment.direct.configuratie

import nl.nlportal.core.tenancy.GeheimVerwijzing
import nl.nlportal.core.tenancy.NietErfbaar

/**
 * De configuratie van payment-direct voor één tenant: `modules.payment-direct` in het tenantbestand. De bron zelf (url en de
 * ondertekening van uitgaande aanroepen) staat onder `koppelingen`, per profiel gekozen via [DirectPaymentProfiel.koppeling].
 */
data class DirectPaymentConfiguratie(
    /** De URL die de betaalprovider aanroept; zet hem in het verzoek zodat hij per omgeving en tenant verschilt. */
    @NietErfbaar val webhookUrl: String? = null,
    /** De URL van een eigen sjabloon (huisstijl) voor de betaalpagina van de provider; weglaten geeft de standaardpagina van de provider. */
    @NietErfbaar val customTemplateUrl: String? = null,
    /** Of de betaalpagina van de provider na de betaling zelf een resultaatpagina toont; weglaten geeft niet (de inwoner gaat direct terug naar het portaal). */
    @NietErfbaar val toonResultaatPagina: Boolean = false,
    /**
     * De hosts waarnaar de `redirectUrl` van een betaling mag wijzen (de gehoste betaalpagina van de provider, niet zijn API-host): hostnamen
     * in kleine letters met optioneel een poort, zonder schema, pad of jokerteken, minstens een. Een URL buiten de lijst bereikt de frontend niet (ASVS 3.7.2).
     */
    @NietErfbaar val redirectHosts: List<String>,
    /** De betaalprofielen van de tenant per naam, minstens één; een betaling kiest een profiel op naam of op PSP-ID. */
    @NietErfbaar val profielen: Map<String, DirectPaymentProfiel>,
) {
    /** Het profiel met deze naam, anders het profiel met dit PSP-ID. */
    fun profiel(identificatie: String): DirectPaymentProfiel? = profielen[identificatie] ?: profielen.values.firstOrNull { it.pspId == identificatie }
}

/** Eén betaalprofiel (een PSP-ID) van een tenant. */
data class DirectPaymentProfiel(
    /** Het PSP-ID: de merchant-identificatie van de gemeente bij de betaalprovider. */
    val pspId: String,
    /** De taal van de betaalpagina; weglaten geeft `nl_NL`, tenzij het verzoek een taal meegeeft. */
    val taal: String = "nl_NL",
    /** De valuta van de betaling als ISO-code; weglaten geeft `EUR`. */
    val valuta: String = "EUR",
    /** De pagina waar de inwoner na de betaling terugkomt, tenzij het verzoek een eigen adres meegeeft. */
    val returnUrl: String,
    /** De koppeling onder `koppelingen` met de url en de API-sleutel van dit profiel; standaard die met de modulenaam. */
    val koppeling: String? = null,
    /** Het sleutel-ID waarmee de provider de postsale-webhook ondertekent; geen geheim, maar wel van één tenant. */
    @NietErfbaar val webhookSleutelId: String? = null,
    /** Verwijzing naar het geheim waarmee de handtekening van de postsale-webhook wordt gecontroleerd; hoort samen met `webhookSleutelId`. */
    val webhookGeheim: GeheimVerwijzing? = null,
    /** Of de inwoner met een creditcard mag betalen; weglaten geeft niet. */
    val creditcardAan: Boolean = false,
    /** Hoe vaak een inwoner een mislukte betaling mag herhalen, minstens 1; weglaten geeft 1. */
    val aantalPogingen: Int = 1,
) {
    fun koppelingNaam(): String = koppeling ?: DirectPaymentTenantConfiguratie.NAAM
}