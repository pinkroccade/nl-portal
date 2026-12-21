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
package nl.nlportal.core.tenancy

import com.fasterxml.jackson.annotation.JsonValue
import nl.nlportal.core.util.ModuleNotConfiguredException
import java.time.Duration
import kotlin.reflect.KClass

/** Tenantsleutel: het OIN (twintig cijfers) van de overheidsorganisatie. */
@JvmInline
value class Oin(
    val value: String,
) {
    init {
        require(value.matches(FORMAAT)) { "Een OIN bestaat uit 20 cijfers" }
    }

    override fun toString() = value

    companion object {
        const val PATROON = "^[0-9]{20}$"
        private val FORMAAT = Regex(PATROON)
    }
}

/** De gemeentecode (#1042): de viercijferige CBS-code van de gemeente van een tenant, als tekst met voorloopnul; geen tenantsleutel (dat is de [Oin]). */
object Gemeentecode {
    const val PATROON = "^[0-9]{4}$"
}

/** Een waarde die in het tenantbestand als tekst staat; [waarde] is de spelling in het bestand en in het schema. */
interface TenantbestandWaarde {
    val waarde: String
}

enum class Omgevingstype(
    @get:JsonValue override val waarde: String,
) : TenantbestandWaarde {
    PRODUCTIE("productie"),
    ACCEPTATIE("acceptatie"),
    TEST("test"),
    ONTWIKKELING("ontwikkeling"),
}

enum class Inlogmiddel(
    @get:JsonValue override val waarde: String,
) : TenantbestandWaarde {
    DIGID("digid"),
    DIGID_MACHTIGEN("digid-machtigen"),
    YIVI("yivi"),
    EHERKENNING("eherkenning"),

    /** Lokale gebruikersnaam en wachtwoord van Keycloak; alleen voor omgevingen die geen productie zijn. */
    GEBRUIKERSNAAM("gebruikersnaam"),
}

/** Volgorde is de rangorde: een hoger niveau is betrouwbaarder. */
enum class Betrouwbaarheidsniveau(
    @get:JsonValue override val waarde: String,
) : TenantbestandWaarde {
    BASIS("basis"),
    MIDDEN("midden"),
    SUBSTANTIEEL("substantieel"),
    HOOG("hoog"),
}

/** Het uiterlijk van de gemeente; de frontend haalt dit per tenant op. */
data class Thema(
    /** De naam van de portal zoals de inwoner die ziet, bijvoorbeeld in de titel van het browsertabblad. */
    val titel: String,
    /** Het logo van de gemeente: een verwijzing naar een bestand in de assetmap van de tenant (`/api/public/tenant-assets/<bestand>`, PNG, JPEG, WebP of SVG tot 256 KiB) of een `data:`-URI. Weglaten laat het logo uit het tenantbestand weg. */
    val logo: String? = null,
    /** Het pictogram in het browsertabblad, met dezelfde mogelijkheden en eisen als `logo`. Weglaten laat het pictogram uit het tenantbestand weg. */
    val favicon: String? = null,
    /** CSS-tekst die het uiterlijk van de portal aanpast (kleuren en lettertypen); de frontend zet hem in één inline stijlblok. Weglaten voegt geen eigen stijl toe. */
    val stijl: String? = null,
    /** De links onderaan de portal. Weglaten geeft geen footerlinks uit het tenantbestand. */
    val footer: ThemaFooter? = null,
)

/**
 * De links in de footer van de portal, alleen de URL: het label komt uit de vertalingen van de frontend. Een link die niet is
 * ingesteld wordt niet getoond. Alle links zijn `https:`, het telefoonnummer is een `tel:`-link (zie [ThemaFooter.ONGELDIG]).
 */
data class ThemaFooter(
    /** Verwijzing naar de privacyverklaring van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. */
    val privacy: String? = null,
    /** Verwijzing naar de gebruiksvoorwaarden, een `https:`-URL zonder spaties. Weglaten laat de link weg. */
    val voorwaarden: String? = null,
    /** Verwijzing naar de proclaimer (disclaimer) van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. */
    val proclaimer: String? = null,
    /** Verwijzing naar de toegankelijkheidsverklaring van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. */
    val toegankelijkheid: String? = null,
    /** Verwijzing naar de cookieverklaring van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. */
    val cookies: String? = null,
    /** Verwijzing naar de vacaturepagina van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. */
    val vacatures: String? = null,
    /** Verwijzing naar de persinformatie van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. */
    val pers: String? = null,
    /** Het telefoonnummer van de gemeente als `tel:`-link zonder spaties. Weglaten laat de link weg. */
    val telefoon: String? = null,
    /** Verwijzing naar het contactformulier van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. */
    val contactformulier: String? = null,
) {
    /** De ingestelde links per sleutel, zoals die in het tenantbestand heten. */
    fun links(): Map<String, String> =
        linkedMapOf(
            "privacy" to privacy,
            "voorwaarden" to voorwaarden,
            "proclaimer" to proclaimer,
            "toegankelijkheid" to toegankelijkheid,
            "cookies" to cookies,
            "vacatures" to vacatures,
            "pers" to pers,
            "telefoon" to telefoon,
            "contactformulier" to contactformulier,
        ).mapNotNull { (sleutel, url) -> url?.let { sleutel to it } }.toMap()

    companion object {
        const val LINK_PATROON = "^https://\\S+$"
        const val TELEFOON_PATROON = "^tel:\\S+$"
        private val LINK = Regex(LINK_PATROON)
        private val TELEFOON = Regex(TELEFOON_PATROON)

        /** Of [url] een toegestane waarde is voor de footerlink [sleutel]: `tel:` voor het telefoonnummer, anders `https:`. */
        fun isGeldig(
            sleutel: String,
            url: String,
        ) = (if (sleutel == "telefoon") TELEFOON else LINK).matches(url)
    }
}

/** Sessietijden (ADR 0022 besluit 5): een tenant mag alleen strenger instellen dan 15 minuten en 8 uur. */
data class Sessie(
    /** Hoe lang een ingelogde gebruiker niets mag doen voordat de portaalsessie verloopt. Hoogstens 15 minuten en niet langer dan `absoluut`; weglaten geeft 15 minuten. */
    val inactiviteit: Duration = MAX_INACTIVITEIT,
    /** Hoe lang een portaalsessie hoogstens duurt, ook bij continu gebruik, gerekend vanaf het inloggen. Hoogstens 8 uur; weglaten geeft 8 uur. */
    val absoluut: Duration = MAX_ABSOLUUT,
) {
    fun binnenGrenzen() =
        inactiviteit.isPositive() && inactiviteit <= MAX_INACTIVITEIT &&
            absoluut.isPositive() && absoluut <= MAX_ABSOLUUT &&
            inactiviteit <= absoluut

    companion object {
        val MAX_INACTIVITEIT: Duration = Duration.ofMinutes(15)
        val MAX_ABSOLUUT: Duration = Duration.ofHours(8)
    }
}

/**
 * De client-registratie van de backend (de BFF) bij de Keycloak-realm van de tenant (ADR 0022). De private sleutel staat
 * niet in het tenantbestand maar in een bestand dat de secret store aanlevert (bestandsmount); alleen het pad staat hier.
 * Issuer, sleutelpad en interne basis-URL horen bij precies één tenant en komen nooit uit de gedeelde basis ([NietErfbaar]).
 */
data class Authenticatie(
    /** De publieke issuer van de realm; komt terug in het ID-token en in de `iss`-parameter van de callback. */
    @NietErfbaar val issuer: String,
    /** Het pad naar de private JWK (RSA, PS256, met `kid`) voor `private_key_jwt`. */
    @NietErfbaar val sleutelBestand: String,
    /** De enige vertrouwelijke client van de tenant; weglaten geeft [STANDAARD_CLIENT_ID]. */
    val clientId: String = STANDAARD_CLIENT_ID,
    /** Optioneel adres van de realm voor serververkeer (token- en JWKS-endpoint) als de publieke issuer intern niet bereikbaar is. */
    @NietErfbaar val interneBasisUrl: String? = null,
) {
    companion object {
        const val STANDAARD_CLIENT_ID = "nl-portal-backend"
    }
}

/**
 * Verwijzing naar een geheim in de secret store, op naam. Het tenantbestand bevat nooit het geheim zelf (story 12); de naam
 * wordt bij het opstarten opgelost via [GeheimenBron]. Een eigenschap van dit type komt nooit uit de gedeelde basis (story 11).
 */
@JvmInline
value class GeheimVerwijzing(
    val naam: String,
) {
    init {
        require(naam.matches(FORMAAT)) { "Een geheimverwijzing is de naam van een geheim in de secret store, geen waarde" }
    }

    /**
     * Valt de naam onder de naamruimte van [oin]? Het eerste segment van de naam is de OIN (daarna `.`, `-` of `_`), zodat een bestand
     * nooit naar de geheimen van een andere tenant kan verwijzen (ADR 0021 besluit 4 punt 5).
     */
    fun valtOnder(oin: String) = naam.length > oin.length + 1 && naam.startsWith(oin) && naam[oin.length] in SCHEIDINGSTEKENS

    /** De naam is geen geheim; de tekstweergave laat wel zien dat het een verwijzing is. */
    override fun toString() = "geheim:$naam"

    companion object {
        const val PATROON = "^[a-z0-9]+([._-][a-z0-9]+)*$"
        private val FORMAAT = Regex(PATROON)
        private const val SCHEIDINGSTEKENS = "._-"
    }
}

/**
 * Markeert een eigenschap van een configuratieklasse als credential of sleutelverwijzing van één tenant: de waarde komt nooit
 * uit de gedeelde basis (`base.yaml`), ook niet als het geen [GeheimVerwijzing] is (bijvoorbeeld een client-ID of sleutelpad).
 * Een eigenschap van het type [GeheimVerwijzing] is altijd niet-erfbaar, zonder deze annotatie.
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.RUNTIME)
annotation class NietErfbaar

enum class TenantKoppelingAuthType(
    @get:JsonValue override val waarde: String,
) : TenantbestandWaarde {
    API_KEY("api-key"),
    BEARER("bearer"),
    ZGW_JWT("zgw-jwt"),
    OAUTH2_CLIENT_CREDENTIALS("oauth2-client-credentials"),
    OAUTH2_PRIVATE_KEY_JWT("oauth2-private-key-jwt"),

    /** Worldline Direct (`GCS v1HMAC`): elk verzoek wordt ondertekend met `clientId` (sleutel-ID) en `secret`. */
    GCS_V1_HMAC("gcs-v1-hmac"),

    /** Bewust geen authenticatie door de app: de bron zit achter de cloud gateway, die per gemeente zelf authenticeert (mTLS). */
    GEEN("geen"),
}

/** Authenticatie van een koppeling; welke velden verplicht zijn hangt van [type] af (zie [ontbrekendeVelden]). */
data class TenantKoppelingAuth(
    /** Hoe de portal zich bij het bronsysteem bekendmaakt; bepaalt welke van de overige velden verplicht zijn. */
    val type: TenantKoppelingAuthType,
    /** De naam van de HTTP-header waarin de API-sleutel meegaat. Verplicht bij `api-key`; een geldige headernaam, niet Host, Cookie, Content-Length of Transfer-Encoding. */
    val headerNaam: String? = null,
    /** Verwijzing naar het geheim met de API-sleutel zelf. Verplicht bij `api-key`. */
    val waarde: GeheimVerwijzing? = null,
    /** Verwijzing naar het geheim met het vaste token. Verplicht bij `bearer`. */
    val token: GeheimVerwijzing? = null,
    /** De client-ID waarmee de portal zich bij het bronsysteem aanmeldt (bij `gcs-v1-hmac` het sleutel-ID). Verplicht bij `zgw-jwt`, `oauth2-client-credentials`, `oauth2-private-key-jwt` en `gcs-v1-hmac`. */
    @NietErfbaar val clientId: String? = null,
    /** Verwijzing naar het geheim dat bij de client-ID hoort. Verplicht bij `zgw-jwt`, `oauth2-client-credentials` en `gcs-v1-hmac`; bij `zgw-jwt` minstens 32 tekens lang. */
    val secret: GeheimVerwijzing? = null,
    /** Het adres waar de portal een toegangstoken ophaalt, een `http(s)`-URL zonder inloggegevens (in productie en acceptatie alleen `https`). Verplicht bij `oauth2-client-credentials` en `oauth2-private-key-jwt`. */
    val tokenUrl: String? = null,
    /** Het pad naar de private sleutel waarmee de portal zich aanmeldt. Verplicht bij `oauth2-private-key-jwt`; het pad staat in een map met de OIN van deze tenant en nergens in een map van een andere tenant. */
    @NietErfbaar val privateKeyBestand: String? = null,
) {
    /** De namen (zoals in het tenantbestand) van de verplichte velden die voor [type] nog ontbreken. */
    fun ontbrekendeVelden(): List<String> =
        when (type) {
            TenantKoppelingAuthType.API_KEY -> listOf("headerNaam" to headerNaam, "waarde" to waarde)
            TenantKoppelingAuthType.BEARER -> listOf("token" to token)
            TenantKoppelingAuthType.ZGW_JWT -> listOf("clientId" to clientId, "secret" to secret)
            TenantKoppelingAuthType.OAUTH2_CLIENT_CREDENTIALS -> listOf("tokenUrl" to tokenUrl, "clientId" to clientId, "secret" to secret)
            TenantKoppelingAuthType.OAUTH2_PRIVATE_KEY_JWT -> listOf("tokenUrl" to tokenUrl, "clientId" to clientId, "privateKeyBestand" to privateKeyBestand)
            TenantKoppelingAuthType.GCS_V1_HMAC -> listOf("clientId" to clientId, "secret" to secret)
            TenantKoppelingAuthType.GEEN -> emptyList()
        }.filter { (_, waarde) -> waarde == null || (waarde is String && waarde.isBlank()) }.map { it.first }

    /** Geen geheim in de tekstweergave: alleen of een verwijzing is gezet. */
    override fun toString() = "TenantKoppelingAuth(type=$type, headerNaam=$headerNaam, clientId=$clientId, tokenUrl=$tokenUrl)"
}

/**
 * Een koppeling van een tenant naar een bronsysteem, zoals die in het tenantbestand staat (`koppelingen.<naam>`). De naam is
 * de modulenaam, of een eigen naam voor een tweede koppeling van dezelfde module (`registry.current(module, naam)`).
 */
data class TenantKoppeling(
    /** Het basisadres van het bronsysteem, een `http(s)`-URL met een host en zonder inloggegevens; in productie en acceptatie alleen `https`. */
    val url: String,
    /** Hoe de portal zich bij dit bronsysteem authenticeert. */
    val auth: TenantKoppelingAuth,
    /** De leverancier van het bronsysteem, ter informatie bij de koppeling. Weglaten laat het onbekend; het verandert het gedrag niet. */
    val leverancier: String? = null,
    /** De versie van het bronsysteem of van zijn API. Weglaten laat het onbekend; het verandert het gedrag niet. */
    val versie: String? = null,
)

/**
 * De vorm van het tenantbestand, bron van het gegenereerde JSON-schema en van de validator. Bewust gescheiden van
 * [TenantDefinition]: dit is wat de beheerder schrijft, dat is wat de runtime gebruikt.
 *
 * [modules] is `modules.<naam>`: de configuratie die een module via [TenantModuleConfiguratie] bijdraagt. De typen staan niet
 * hier maar bij de module; schema en loader lezen ze via de SPI.
 */
data class TenantBestand(
    /** Het OIN van de gemeente: twintig cijfers, tussen aanhalingstekens. Het bestand heet `<oin>.yaml`. Staat nooit in de gedeelde basis. */
    val oin: String,
    /** De naam van de gemeente, zoals die bij de inlogdienst als clientnaam verschijnt. Staat nooit in de gedeelde basis. */
    val naam: String,
    /** Optioneel: de viercijferige CBS-code van de gemeente (tussen aanhalingstekens, i.v.m. de voorloopnul); verplicht voor een module die erom vraagt ([TenantModuleConfiguratie.vereistGemeentecode]). */
    val gemeentecode: String? = null,
    /** Soort omgeving: `productie`, `acceptatie`, `test` of `ontwikkeling`. In productie en acceptatie zijn koppelingen alleen `https`; in productie is inloggen met gebruikersnaam niet toegestaan en is het minimumniveau minstens substantieel. */
    val omgevingstype: Omgevingstype,
    /** De hostnamen waarop de portal van deze gemeente bereikbaar is, in kleine letters, zonder poort of IP-adres. Minstens één; een domein hoort bij precies één tenant. Staat nooit in de gedeelde basis. */
    val domeinen: List<String>,
    /** Het uiterlijk van de portal van deze gemeente. */
    val thema: Thema,
    /** De inlogmiddelen die deze gemeente aanbiedt. Minstens één; `gebruikersnaam` alleen buiten productie. */
    val inlogmiddelen: List<Inlogmiddel>,
    /** De registratie van de portal bij de Keycloak-realm van de gemeente. */
    val authenticatie: Authenticatie,
    /** Het laagste betrouwbaarheidsniveau waarmee een gebruiker mag inloggen; weglaten geeft `substantieel`. In productie niet lager dan substantieel. */
    val minimumNiveau: Betrouwbaarheidsniveau = Betrouwbaarheidsniveau.SUBSTANTIEEL,
    /** De sessietijden van de portaalsessie; weglaten geeft de maximale tijden (15 minuten inactiviteit, 8 uur absoluut). */
    val sessie: Sessie = Sessie(),
    /** De bronsystemen van deze gemeente, onder een eigen naam: de modulenaam, of een eigen naam voor een tweede koppeling van dezelfde module. Weglaten geeft geen koppelingen. */
    val koppelingen: Map<String, TenantKoppeling> = emptyMap(),
    /** De instellingen per module, onder de modulenaam. Alleen een module met een eigen configuratie hoort hier; weglaten geeft geen modulegegevens. */
    val modules: Map<String, Any?> = emptyMap(),
)

/** Het onveranderlijke domeinmodel van één tenant, na validatie. */
data class TenantDefinition(
    /** Het OIN van de gemeente, de sleutel van de tenant. */
    val oin: Oin,
    /** De naam van de gemeente. */
    val naam: String,
    /** Soort omgeving: productie, acceptatie, test of ontwikkeling. */
    val omgevingstype: Omgevingstype,
    /** De hostnamen waarop de portal van deze gemeente bereikbaar is. */
    val domeinen: List<String>,
    /** Het uiterlijk van de portal van deze gemeente. */
    val thema: Thema,
    /** De inlogmiddelen die deze gemeente aanbiedt. */
    val inlogmiddelen: Set<Inlogmiddel>,
    /** De registratie van de portal bij de Keycloak-realm van de gemeente. */
    val authenticatie: Authenticatie,
    /** Het laagste betrouwbaarheidsniveau waarmee een gebruiker mag inloggen. */
    val minimumNiveau: Betrouwbaarheidsniveau,
    /** De sessietijden van de portaalsessie. */
    val sessie: Sessie,
    /** De bronsystemen van deze gemeente, onder hun koppelingsnaam. */
    val koppelingen: Map<String, TenantKoppeling> = emptyMap(),
    /** De gebonden en gevalideerde modulegegevens per modulenaam; lees ze via [module]. */
    val modules: Map<String, Any> = emptyMap(),
    /** De CBS-gemeentecode van de tenant, of `null` als het tenantbestand er geen heeft; een module die haar nodig heeft, weigert dan (fail-closed). */
    val gemeentecode: String? = null,
) {
    /** De configuratie van de module met precies de klasse [klasse] voor deze tenant, of `null` als de tenant er geen heeft. */
    fun <T : Any> module(klasse: KClass<T>): T? = modules.values.firstOrNull { it::class == klasse }?.let { klasse.javaObjectType.cast(it) }

    inline fun <reified T : Any> module(): T? = module(T::class)

    /** Als [module], maar een tenant zonder configuratie voor de module is een fout: de module is voor deze tenant niet ingericht. */
    fun <T : Any> requireModule(klasse: KClass<T>): T = module(klasse) ?: throw ModuleNotConfiguredException(klasse.simpleName ?: "module", "Tenant $oin: modulegegevens")

    inline fun <reified T : Any> requireModule(): T = requireModule(T::class)
}