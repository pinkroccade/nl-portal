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

import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm

/** Namen en paden van de BFF op één plek (de prototype-filters herhaalden ze). */
object BffNamen {
    /** Verwijst naar de lopende login in Redis; `__Host-`, HttpOnly, Secure, `SameSite=Lax` (de callback is cross-site). */
    const val FLOW_COOKIE = "__Host-nlp-flow"

    /** De sessie na het inloggen: `__Host-Http-`, HttpOnly, Secure, `SameSite=Strict` (RFC 10017, ASVS 3.3.2). */
    const val SESSIE_COOKIE = "__Host-Http-NLP"

    /** CSRF-token voor de SPA: een leesbaar cookie dat de SPA in de `X-XSRF-TOKEN`-header terugstuurt. */
    const val CSRF_COOKIE = "__Host-XSRF-TOKEN"

    const val INLOGPAD = "/oauth2/authorization/"
    const val CALLBACKPAD = "/login/oauth2/code/"
    const val UITLOGPAD = "/logout"
    const val SESSIEPAD = "/api/public/sessie"

    /** Meldt activiteit van de gebruiker zonder iets anders te doen: het filter registreert de activiteit, het endpoint antwoordt 204. Alleen `POST`, dus met Origin-regel en CSRF; alleen voor een ingelogde sessie. */
    const val ACTIVITEITPAD = "/api/sessie/activiteit"

    /**
     * Header voor een request dat de SPA uit zichzelf doet, niet door een handeling van de gebruiker (bijvoorbeeld de poll naar
     * ongelezen berichten). Zo'n request telt niet als activiteit en houdt de sessie dus niet open.
     */
    const val ACHTERGROND_HEADER = "X-NLP-Achtergrond"
    const val GRAPHQLPAD = "/graphql"

    /** Benoemde CSRF/Origin-uitzondering (exact pad, alleen POST): de postsale-webhook met eigen handtekeningcontrole in de betaalmodule. */
    const val POSTSALE_WEBHOOK = "/api/public/payment/direct/postsale"

    /** Benoemde CSRF/Origin-uitzondering (exact pad, alleen POST): back-channel logout van de IdP (T24, #523); het logout-token is zelf de authenticatie. De host bepaalt de tenant. */
    const val BACKCHANNEL_LOGOUT = "/api/public/backchannel-logout"

    /** De gebeurtenis in het logout-token (OIDC Back-Channel Logout 1.0, par. 2.4). */
    const val LOGOUT_EVENT = "http://schemas.openid.net/event/backchannel-logout" // NOSONAR: event-identifier (URI-naam) uit de OIDC-spec, geen netwerkverbinding

    /** Het veilige return-pad na het inloggen, door de pre-auth-sessie meegedragen. */
    const val RETURN_TO = "return_to"

    /** Begin van de login (voor de `auth_time`-controle van `prompt=login`). */
    const val LOGIN_START = "login_start"

    /** Het algoritme van de ondertekening van het ID-token; gelijk aan `defaultSignatureAlgorithm` van het realm-template (realmtest). */
    val ID_TOKEN_ALGORITME: SignatureAlgorithm = SignatureAlgorithm.RS256

    const val EXCHANGE_RETURN_TO = "nl.nlportal.bff.returnTo"
    const val EXCHANGE_UITLOG_URL = "nl.nlportal.bff.uitlogUrl"

    /** Een pad dat na het inloggen mag: relatief, één begin-slash, vaste tekenset. */
    val VEILIG_PAD = Regex("^/(?!/)[A-Za-z0-9/_.~%=&?-]*$")
}