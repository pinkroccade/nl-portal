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
package nl.nlportal.zakenapi.client

import nl.nlportal.core.tenancy.ModuleContext
import nl.nlportal.core.tenancy.ModuleOvertreding
import nl.nlportal.core.tenancy.NietErfbaar
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.tenancy.TenantModuleConfiguratie
import nl.nlportal.machtigingsbereik.MachtigingsbereikConfiguratie
import java.time.Duration
import java.util.Locale
import java.util.UUID
import kotlin.reflect.KClass

/**
 * De zaakbronnen van één tenant, onder `modules.zaken.bronnen` in het tenantbestand. Elke bron is een ZGW-zaaksysteem met eigen
 * koppelingen; de URL en de authenticatie staan onder `koppelingen`, nooit hier ([ZaakBronKoppelingen] noemt alleen namen, ZB-O3).
 * De bronnen staan als map met de sleutel van de bron als naam (het tenantbestand kent geen lijsten van mappen). Een tenant met één bron
 * gedraagt zich als voorheen met `modules.zakenapi`.
 *
 * Deze waarden horen bij de gemeente en komen nooit uit `base.yaml` ([NietErfbaar]).
 *
 * @property hoofdbron de sleutel van de bron die geldt voor een verwijzing zonder bron en voor `Machtigingsbereik.zaaktypen`; weglaten
 * mag alleen bij één bron, bij meer bronnen is de keuze uitdrukkelijk (de volgorde in een bestand beslist niet).
 * @property bronnen de bronnen van de tenant per sleutel, minstens één.
 * @property maxPaginagrootte het grootste `pageSize` van de zakenlijst; weglaten geeft [ZakenTenantConfiguratie.STANDAARD_MAX_PAGINAGROOTTE]. Hoogstens [ZakenTenantConfiguratie.HARDE_MAX_PAGINAGROOTTE].
 * @property maxAantal het grootste `page × pageSize`: zoveel zaken leest elke bron voor één pagina; weglaten geeft [ZakenTenantConfiguratie.STANDAARD_MAX_AANTAL]. Hoogstens [ZakenTenantConfiguratie.HARDE_MAX_AANTAL].
 */
data class ZakenConfiguratie(
    @NietErfbaar val hoofdbron: String? = null,
    @NietErfbaar val bronnen: Map<String, ZaakBronConfiguratie>,
    @NietErfbaar val maxPaginagrootte: Int? = null,
    @NietErfbaar val maxAantal: Int? = null,
) {
    /** De sleutel van de hoofdbron: de gekozen, anders de eerste. De validatie bij het opstarten garandeert dat hij bestaat. */
    fun hoofdbronSleutel(): String = hoofdbron ?: bronnen.keys.first()

    fun bron(sleutel: String): ZaakBronConfiguratie? = bronnen[sleutel]
}

/**
 * Eén zaakbron; de sleutel (de naam onder `bronnen`) is technisch, komt in de URL en in de status en is functioneel, nooit de productnaam van
 * het systeem (ZB-F3).
 *
 * @property label de naam voor de inwoner per taal (`nl`, `en`); `nl` is verplicht en de terugval. Nooit de systeemnaam.
 * @property koppelingen de namen van de koppelingen onder `koppelingen` die bij deze bron horen.
 * @property zgwVersie de ZGW-standaardversie van de bron, bijvoorbeeld `1.5`; moet in de [ZgwVersieMatrix] staan, anders weigert het opstarten.
 * @property deadline hoe lang het ophalen van de zakenlijst bij deze bron mag duren; weglaten geeft [ZakenTenantConfiguratie.STANDAARD_DEADLINE]. Daarna is de bron een ontbrekende bron (ZB-D1).
 * @property cacheTtl hoe lang catalogusgegevens van deze bron bewaard blijven; weglaten geeft [ZakenTenantConfiguratie.STANDAARD_CACHE_TTL].
 * @property uitgeslotenZaaktypen UUID's van zaaktypen die nooit uit déze bron komen (ZB-M5); voor een andere bron betekent dezelfde UUID niets.
 * @property nnpKvkQueryIdentificatoren zoek een bedrijf als niet-natuurlijk persoon (`kvkNummer`) in plaats van op `annIdentificatie`.
 * @property bronorganisatie het RSIN dat de zaken van deze bron dragen; is het gezet, dan laat de bron elke zaak met een andere
 * `bronorganisatie` weg (ZB-Z6).
 * @property rolNafilter alleen voor een leesbron (de hoofdbron negeert het): controleert elke zaak uit een antwoord van de bron zelf op een rol
 * `initiator` met de identificatie uit de sessie, zodat een bron die het rolfilter negeert niets lekt (ZB-Z4). Standaard aan; uit zetten kan
 * alleen als de bron het rolfilter aantoonbaar toepast (zie het threat model, open punt 12). Kost per zaak een aanvraag naar de Zaken API van de bron.
 */
data class ZaakBronConfiguratie(
    val label: Map<String, String>,
    val koppelingen: ZaakBronKoppelingen,
    val zgwVersie: String,
    val deadline: Duration? = null,
    val cacheTtl: Duration? = null,
    val uitgeslotenZaaktypen: List<String> = emptyList(),
    val nnpKvkQueryIdentificatoren: Boolean = false,
    val bronorganisatie: String? = null,
    val rolNafilter: Boolean = true,
) {
    /** De uitgesloten zaaktypen als UUID; de validatie bij het opstarten garandeert dat het UUID's zijn. */
    fun uitgeslotenZaaktypeIds(): List<UUID> = uitgeslotenZaaktypen.map { UUID.fromString(it) }

    /** Het label voor [taal], met `nl` als terugval. */
    fun labelVoor(taal: Locale): String = label[taal.language] ?: label.getValue(TERUGVAL_TAAL)

    companion object {
        const val TERUGVAL_TAAL = "nl"
    }
}

/**
 * De koppelingen (namen onder `koppelingen`) van één bron. [documenten] is een van de document-API's van `modules.documenten-api`.
 * [besluiten] is optioneel: een bron zonder Besluiten-koppeling heeft geen besluiten.
 */
data class ZaakBronKoppelingen(
    val zaken: String,
    val catalogi: String,
    val documenten: String,
    val besluiten: String? = null,
)

/** Draagt [ZakenConfiguratie] bij aan het tenantbestand; geregistreerd via `META-INF/services`. */
class ZakenTenantConfiguratie : TenantModuleConfiguratie<ZakenConfiguratie> {
    override val naam = NAAM
    override val klasse: KClass<ZakenConfiguratie> = ZakenConfiguratie::class

    /**
     * Modulegegevens zonder de koppelingen waar ze naar verwijzen, vallen bij het laden op en niet pas bij de eerste inwoner. Elke
     * melding noemt pad en regel, nooit de waarde.
     */
    override fun valideer(
        configuratie: ZakenConfiguratie,
        context: ModuleContext,
    ): List<ModuleOvertreding> =
        valideer(configuratie) +
            configuratie.bronnen.flatMap { (sleutel, bron) ->
                val pad = "bronnen.$sleutel.koppelingen"
                bron.koppelingen.alsLijst().mapNotNull { (veld, koppeling) ->
                    if (koppeling in context.koppelingen) null else ModuleOvertreding("$pad.$veld", "er is geen koppeling met deze naam onder koppelingen")
                }
            }

    override fun valideer(configuratie: ZakenConfiguratie): List<ModuleOvertreding> =
        buildList {
            if (configuratie.bronnen.isEmpty()) add(ModuleOvertreding("bronnen", "minstens een bron"))
            configuratie.bronnen.forEach { (sleutel, bron) ->
                val pad = "bronnen.$sleutel"
                if (!SLEUTEL.matches(sleutel)) {
                    add(ModuleOvertreding("bronnen", "een sleutel bestaat uit kleine letters, cijfers en streepjes, begint met een letter en heeft hoogstens $MAX_SLEUTEL tekens"))
                } else if (sleutel in GERESERVEERDE_SLEUTELS) {
                    add(ModuleOvertreding("bronnen", "een sleutel is gereserveerd (${GERESERVEERDE_SLEUTELS.joinToString()}) omdat hij botst met een route van het portaal; kies een functionele naam, bijvoorbeeld 'vergunningen'"))
                }
                addAll(valideerLabel(bron, pad))
                bron.koppelingen.alsLijst().forEach { (veld, koppeling) ->
                    if (koppeling.isBlank()) add(ModuleOvertreding("$pad.koppelingen.$veld", "is leeg"))
                }
                if (!ZGW_VERSIE.matches(bron.zgwVersie)) {
                    add(ModuleOvertreding("$pad.zgwVersie", "geen versie van de vorm 1.5"))
                } else if (!ZgwVersieMatrix.isOndersteund(bron.zgwVersie)) {
                    add(ModuleOvertreding("$pad.zgwVersie", "niet ondersteund; ondersteund: ${ZgwVersieMatrix.ondersteundeVersies.joinToString()}"))
                }
                bron.deadline?.let { if (it.isNegative || it.isZero || it > MAX_DEADLINE) add(ModuleOvertreding("$pad.deadline", "groter dan nul en hoogstens $MAX_DEADLINE")) }
                bron.cacheTtl?.let { if (it.isNegative || it.isZero || it > MAX_CACHE_TTL) add(ModuleOvertreding("$pad.cacheTtl", "groter dan nul en hoogstens $MAX_CACHE_TTL")) }
                bron.uitgeslotenZaaktypen.forEachIndexed { i, waarde ->
                    if (!isUuid(waarde)) add(ModuleOvertreding("$pad.uitgeslotenZaaktypen[$i]", "is geen geldige UUID"))
                }
                bron.bronorganisatie?.let { if (!RSIN.matches(it)) add(ModuleOvertreding("$pad.bronorganisatie", "geen RSIN van negen cijfers")) }
            }
            configuratie.hoofdbron?.let { if (configuratie.bron(it) == null) add(ModuleOvertreding("hoofdbron", "is geen sleutel van een bron")) }
            configuratie.maxPaginagrootte?.let { if (it < 1 || it > HARDE_MAX_PAGINAGROOTTE) add(ModuleOvertreding("maxPaginagrootte", "tussen 1 en $HARDE_MAX_PAGINAGROOTTE")) }
            configuratie.maxAantal?.let { if (it < 1 || it > HARDE_MAX_AANTAL) add(ModuleOvertreding("maxAantal", "tussen 1 en $HARDE_MAX_AANTAL")) }
            if (configuratie.hoofdbron == null && configuratie.bronnen.size > 1) add(ModuleOvertreding("hoofdbron", "vereist bij meer dan een bron"))
        }

    private fun valideerLabel(
        bron: ZaakBronConfiguratie,
        pad: String,
    ): List<ModuleOvertreding> =
        buildList {
            if (bron.label[ZaakBronConfiguratie.TERUGVAL_TAAL].isNullOrBlank()) add(ModuleOvertreding("$pad.label", "vereist een niet-lege tekst voor nl"))
            bron.label.forEach { (taal, tekst) ->
                if (taal !in TALEN) add(ModuleOvertreding("$pad.label.$taal", "geen ondersteunde taal (nl of en)"))
                if (tekst.isBlank()) add(ModuleOvertreding("$pad.label.$taal", "is leeg"))
            }
        }

    private fun ZaakBronKoppelingen.alsLijst(): List<Pair<String, String>> = listOfNotNull("zaken" to zaken, "catalogi" to catalogi, "documenten" to documenten, besluiten?.let { "besluiten" to it })

    /** `UUID.fromString` accepteert ook korte vormen (`1-1-1-1-1`); een zaaktype-ID is de volledige vorm. */
    private fun isUuid(waarde: String) = runCatching { UUID.fromString(waarde).toString() == waarde.lowercase() }.getOrDefault(false)

    companion object {
        /** De sleutel onder `modules`. */
        const val NAAM = "zaken"
        private const val MAX_SLEUTEL = 40
        private val SLEUTEL = Regex("^[a-z][a-z0-9-]{0,${MAX_SLEUTEL - 1}}$")

        /** Routesegmenten onder `/zaken/`: `/zaken/zaak/<uuid>` is de hoofdbron, een bron met deze sleutel zou ermee botsen. */
        val GERESERVEERDE_SLEUTELS = setOf("zaak")
        private val ZGW_VERSIE = Regex("^[0-9]+\\.[0-9]+(\\.[0-9]+)?$")
        private val RSIN = Regex("^[0-9]{9}$")
        private val TALEN = setOf("nl", "en")

        /** Een bron mag niet langer wachten dan de globale deadline van de koppeling (30 seconden). */
        val MAX_DEADLINE: Duration = Duration.ofSeconds(30)

        /** De deadline van een bron voor de zakenlijst zonder `deadline` bij de bron: korter dan het maximum, zodat één trage bron het overzicht niet tot de grens ophoudt. */
        val STANDAARD_DEADLINE: Duration = Duration.ofSeconds(10)

        /** Een catalogus verandert zelden, maar een uur is de grens voor wat een wijziging in het zaaktype mag nalopen (ZB-C3). */
        val MAX_CACHE_TTL: Duration = Duration.ofHours(1)

        /** Het grootste `pageSize` van de zakenlijst zonder `maxPaginagrootte` in de tenantconfiguratie (ZB-D2; beginwaarde zonder k6-meting tegen een echte bron). */
        const val STANDAARD_MAX_PAGINAGROOTTE = 50

        /** Het grootste `page × pageSize` zonder `maxAantal` in de tenantconfiguratie (ZB-D2; beginwaarde zonder k6-meting tegen een echte bron). */
        const val STANDAARD_MAX_AANTAL = 500

        /** De bovengrens van `maxPaginagrootte`: een tenant kan de bescherming van de bron en het geheugen niet wegconfigureren. */
        const val HARDE_MAX_PAGINAGROOTTE = 200

        /** De bovengrens van `maxAantal`; de pager van core begrenst daarnaast het aantal pagina's per bron. */
        const val HARDE_MAX_AANTAL = 2000

        /** De bewaartermijn van catalogusgegevens zonder `cacheTtl` bij de bron. */
        val STANDAARD_CACHE_TTL: Duration = Duration.ofMinutes(10)
    }
}

/**
 * Een tenant met `modules.machtigingsbereik.bereiken[].zaaktypenPerBron` voor een sleutel die geen leesbron is in `modules.zaken.bronnen`
 * weigert het opstarten (ZB-M2): een stille typefout zou het bereik voor die bron ongemerkt leeg laten, en voor de hoofdbron geldt
 * `zaaktypen`, dus een regel voor de hoofdbron zou stil genegeerd worden. De melding noemt de OIN en
 * het pad, nooit de sleutel of een UUID.
 */
fun controleerZaaktypenPerBron(directory: TenantDirectory) {
    val fouten =
        directory.tenants.mapNotNull { tenant ->
            val zaken = tenant.module(ZakenConfiguratie::class)
            val bekend =
                zaken
                    ?.bronnen
                    ?.keys
                    .orEmpty()
                    .toSet() - setOfNotNull(zaken?.hoofdbronSleutel())
            val genoemd =
                tenant
                    .module(MachtigingsbereikConfiguratie::class)
                    ?.bereiken
                    .orEmpty()
                    .flatMap { it.zaaktypenPerBron.keys }
            if (genoemd.all { it in bekend }) {
                null
            } else {
                "Tenant ${tenant.oin.value}: modules.machtigingsbereik.bereiken[].zaaktypenPerBron noemt geen leesbron uit modules.zaken.bronnen (de hoofdbron gebruikt zaaktypen)"
            }
        }
    check(fouten.isEmpty()) { fouten.joinToString("; ") }
}