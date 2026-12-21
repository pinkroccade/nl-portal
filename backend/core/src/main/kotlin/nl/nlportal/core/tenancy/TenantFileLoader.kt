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

import com.nimbusds.jose.jwk.RSAKey
import nl.nlportal.core.tenancy.TenantFileViolation.Code
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.error.MarkedYAMLException
import org.yaml.snakeyaml.error.YAMLException
import tools.jackson.core.JacksonException
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import java.math.BigInteger
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.io.path.nameWithoutExtension

/** Een reden om een tenantbestand te weigeren. Bevat nooit de waarde zelf, want dat kan een geheim zijn. */
data class TenantFileViolation(
    val code: Code,
    val bestand: String,
    val pad: String?,
    val bericht: String,
) {
    enum class Code {
        GEEN_TENANTBESTANDEN,
        ONLEESBAAR,
        OIN_NIET_GEQUOTE,
        VERPLICHTE_WAARDE_ONTBREEKT,
        ONBEKENDE_EIGENSCHAP,
        ONGELDIGE_WAARDE,
        ONGELDIG_DOMEIN,
        DUBBEL_DOMEIN,
        DUBBELE_OIN,
        BESTANDSNAAM_KLOPT_NIET_MET_OIN,
        GEBRUIKERSNAAM_IN_PRODUCTIE,
        MINIMUMNIVEAU_TE_LAAG_IN_PRODUCTIE,
        MEERDERE_BASISBESTANDEN,
        SESSIETIJD_BUITEN_GRENZEN,
        NIET_ERFBARE_WAARDE_IN_BASIS,
        DUBBELE_ISSUER,
        GEHEIM_NIET_ALS_VERWIJZING,
        GEMEENTECODE_ONTBREEKT,
        KOPPELING_ONVOLLEDIG,
        MODULE_CONFIGURATIE_ONGELDIG,
        GEHEIM_VAN_ANDERE_TENANT,
        SLEUTELBESTAND_ONTBREEKT,
        SLEUTELBESTAND_ONGELDIG,
        DUBBELE_KEYID,
        DUBBELE_CLIENTSLEUTEL,
        ASSET_ONTBREEKT,
        ASSET_ONGELDIG,
    }

    override fun toString() = "$bestand${pad?.let { " ($it)" } ?: ""}: $code - $bericht"
}

data class TenantFileResult(
    val tenants: List<TenantDefinition>,
    val violations: List<TenantFileViolation>,
) {
    fun orThrow(): List<TenantDefinition> = if (violations.isEmpty()) tenants else throw InvalidTenantConfigurationException(violations)
}

class InvalidTenantConfigurationException(
    val violations: List<TenantFileViolation>,
) : IllegalStateException("Ongeldige tenantbestanden:\n" + violations.joinToString("\n") { " - $it" })

/** De uitkomst van het lezen van één tenantbestand als YAML, nog zonder schema of regels. */
internal sealed interface RuweInhoud {
    data class Waarden(
        val waarden: Map<String, Any?>,
    ) : RuweInhoud

    data class Geweigerd(
        val code: Code,
        val bericht: String,
    ) : RuweInhoud
}

/**
 * Leest de tekst van een tenantbestand als YAML-map. Dit is het YAML-subset dat `scripts/lib/tenantbestand.mjs` ook leest; het corpus in
 * `src/test/resources/tenantbestand-pariteit` houdt beide lezers gelijk (zie TenantFileParityTest).
 */
internal fun leesRuweInhoud(tekst: String): RuweInhoud {
    val opties =
        LoaderOptions().apply {
            isAllowDuplicateKeys = false
            maxAliasesForCollections = 10
            codePointLimit = MAX_BESTAND
        }
    return try {
        when (val waarde = Yaml(SafeConstructor(opties)).load<Any?>(tekst)) {
            null -> {
                RuweInhoud.Waarden(emptyMap())
            }

            is Map<*, *> -> {
                if (waarde.keys.any { it !is String }) {
                    RuweInhoud.Geweigerd(Code.ONGELDIGE_WAARDE, "Elke sleutel is tekst")
                } else {
                    @Suppress("UNCHECKED_CAST")
                    RuweInhoud.Waarden(waarde as Map<String, Any?>)
                }
            }

            else -> {
                RuweInhoud.Geweigerd(Code.ONLEESBAAR, "De inhoud is geen map van sleutels en waarden")
            }
        }
    } catch (e: YAMLException) {
        val regel = (e as? MarkedYAMLException)?.problemMark?.line?.plus(1)
        RuweInhoud.Geweigerd(Code.ONLEESBAAR, "Geen geldige YAML${regel?.let { " (regel $it)" } ?: ""}")
    }
}

/** Voegt de basis en een tenantbestand samen: mappen diep, al het andere (ook lijsten) vervangt de basis. Het zusterstuk is `voegTenantSamen` in `scripts/lib/tenantbestand.mjs`. */
internal fun voegSamen(
    basis: Map<String, Any?>,
    eigen: Map<String, Any?>,
): Map<String, Any?> {
    val resultaat = LinkedHashMap(basis)
    eigen.forEach { (sleutel, waarde) ->
        val bestaand = resultaat[sleutel]
        @Suppress("UNCHECKED_CAST")
        resultaat[sleutel] =
            if (bestaand is Map<*, *> && waarde is Map<*, *>) {
                voegSamen(bestaand as Map<String, Any?>, waarde as Map<String, Any?>)
            } else {
                waarde
            }
    }
    return resultaat
}

private const val MAX_BESTAND = 64 * 1024

/**
 * Laadt de tenantbestanden uit een map: `base.yaml` (gedeelde basis van de omgeving, optioneel) en per tenant
 * `<oin>.yaml`, dat de basis overschrijft. Dezelfde code draait bij opstarten en als CLI ([TenantValidatorCli]).
 *
 * @param sleutelmap de vaste basismap van de clientsleutels (`nl-portal.sleutelmap`). Met een waarde controleert de loader ook de bestanden: het sleutelbestand
 * van elke tenant bestaat onder `<sleutelmap>/<oin>/` (ook na het oplossen van symlinks) en is een bruikbare sleutel (privé RSA, PS256, kid), en geen twee
 * tenants delen een `kid` of sleutel. Zonder waarde (de validator-CLI zonder `--sleutelmap`, CI van een config-repository zonder geheimen) controleert hij alleen het pad.
 * @param assetmap de vaste basismap van de tenant-assets (`nl-portal.assetmap`). Met een waarde bestaat elk bestand waarnaar `thema.logo` of `thema.favicon` onder
 * [TenantAsset.PAD] verwijst onder `<assetmap>/<oin>/` en voldoet het aan [TenantAsset]; zonder waarde controleert hij alleen de naam.
 */
class TenantFileLoader(
    private val modules: TenantModules = TenantModules.ontdek(),
    private val sleutelmap: Path? = null,
    private val assetmap: Path? = null,
) {
    private val model = TenantSchemaModel(modules)

    fun load(directory: Path): TenantFileResult {
        val violations = mutableListOf<TenantFileViolation>()
        val bestanden =
            if (Files.isDirectory(directory)) {
                Files.list(directory).use { stream ->
                    stream.filter { it.isRegularFile() && it.extension in setOf("yaml", "yml") }.sorted().toList()
                }
            } else {
                emptyList()
            }
        val (basisBestanden, tenantBestanden) = bestanden.partition { it.nameWithoutExtension == BASIS }
        if (tenantBestanden.isEmpty()) {
            return TenantFileResult(emptyList(), listOf(TenantFileViolation(Code.GEEN_TENANTBESTANDEN, directory.fileName?.toString() ?: ".", null, "Geen tenantbestanden gevonden")))
        }

        if (basisBestanden.size > 1) {
            violations += TenantFileViolation(Code.MEERDERE_BASISBESTANDEN, basisBestanden[1].fileName.toString(), null, "Er is één basisbestand; ${basisBestanden[0].fileName} staat er al naast")
        }
        val basis = basisBestanden.firstOrNull()?.let { leesBasis(it, violations) } ?: emptyMap()
        val tenants = tenantBestanden.mapNotNull { leesTenant(it, basis, violations) }

        controleerOverTenants(tenants, violations)
        return TenantFileResult(tenants.map { it.definition }, violations)
    }

    private fun leesBasis(
        pad: Path,
        violations: MutableList<TenantFileViolation>,
    ): Map<String, Any?>? {
        val naam = pad.fileName.toString()
        val map = parse(pad, violations) ?: return null
        val voor = violations.size
        controleerEigenschappen(model.tenantBestand, map, "", naam, violations, verplicht = false)
        controleerNietErfbaar(model.tenantBestand, map, "", naam, violations)
        NIET_ERFBAAR.filter { it in map }.forEach {
            violations += TenantFileViolation(Code.NIET_ERFBARE_WAARDE_IN_BASIS, naam, it, "Dit hoort bij één tenant en kan niet uit de gedeelde basis komen")
        }
        return if (violations.size == voor) map else null
    }

    private fun leesTenant(
        pad: Path,
        basis: Map<String, Any?>,
        violations: MutableList<TenantFileViolation>,
    ): Geladen? {
        val naam = pad.fileName.toString()
        val eigen = parse(pad, violations) ?: return null
        val voor = violations.size

        val oin = eigen["oin"]
        if (oin != null && oin !is String) {
            violations += TenantFileViolation(Code.OIN_NIET_GEQUOTE, naam, "oin", "Een OIN moet tussen aanhalingstekens staan; zonder worden voorloopnullen of cijfers verkeerd gelezen")
            return null
        }

        val gemeentecode = eigen["gemeentecode"]
        if (gemeentecode != null && gemeentecode !is String) {
            violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, naam, "gemeentecode", "Een gemeentecode is tekst en staat tussen aanhalingstekens, bijvoorbeeld \"0518\"; zonder leest YAML er een getal of een andere vorm in")
            return null
        }

        val samengevoegd = voegSamen(basis, eigen)
        controleerEigenschappen(model.tenantBestand, samengevoegd, "", naam, violations, verplicht = true)
        if (violations.size != voor) {
            metOin(violations, voor, samengevoegd["oin"] as? String)
            return null
        }

        val bestand =
            try {
                mapper.convertValue(samengevoegd, TenantBestand::class.java)
            } catch (e: JacksonException) {
                violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, naam, e.path.joinToString(".") { it.propertyName ?: "[]" }.ifEmpty { null }, "Een waarde heeft niet de verwachte vorm")
                metOin(violations, voor, samengevoegd["oin"] as? String)
                return null
            }
        val definitie = controleerBestand(naam, pad.nameWithoutExtension, bestand, violations) ?: return null
        return Geladen(naam, definitie, sleutelmap?.let { controleerSleutelBestand(naam, definitie, it, violations) })
    }

    private fun controleerBestand(
        naam: String,
        bestandsnaam: String,
        bestand: TenantBestand,
        violations: MutableList<TenantFileViolation>,
    ): TenantDefinition? {
        if (!bestand.oin.matches(Regex(Oin.PATROON))) {
            violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, naam, "oin", "Een OIN bestaat uit 20 cijfers")
            return null
        }
        if (bestand.oin != bestandsnaam) {
            violations += TenantFileViolation(Code.BESTANDSNAAM_KLOPT_NIET_MET_OIN, naam, "oin", "Het bestand moet <oin>.yaml heten")
        }
        val voor = violations.size
        if (bestand.gemeentecode != null && !bestand.gemeentecode.matches(GEMEENTECODE)) {
            violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, naam, "gemeentecode", "Een gemeentecode bestaat uit 4 cijfers (de CBS-code, met voorloopnul)")
        }
        controleerDomeinen(naam, bestand, violations)
        controleerInlogmiddelen(naam, bestand, violations)
        controleerSessie(naam, bestand.sessie, violations)
        controleerFooter(naam, bestand.thema.footer, violations)
        controleerAsset(naam, bestand.oin, "thema.logo", bestand.thema.logo, violations)
        controleerAsset(naam, bestand.oin, "thema.favicon", bestand.thema.favicon, violations)
        controleerAuthenticatie(naam, bestand, violations)
        controleerKoppelingen(naam, bestand, violations)
        val gebonden = bindModules(naam, bestand, violations)
        controleerGemeentecode(naam, bestand, gebonden, violations)
        metOin(violations, voor, bestand.oin)
        if (violations.size != voor) return null

        return TenantDefinition(
            oin = Oin(bestand.oin),
            naam = bestand.naam,
            gemeentecode = bestand.gemeentecode,
            omgevingstype = bestand.omgevingstype,
            domeinen = bestand.domeinen,
            thema = bestand.thema,
            inlogmiddelen = bestand.inlogmiddelen.toSet(),
            authenticatie = bestand.authenticatie,
            minimumNiveau = bestand.minimumNiveau,
            sessie = bestand.sessie,
            koppelingen = bestand.koppelingen,
            modules = gebonden,
        )
    }

    private fun controleerDomeinen(
        naam: String,
        bestand: TenantBestand,
        violations: MutableList<TenantFileViolation>,
    ) {
        if (bestand.domeinen.isEmpty()) violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, naam, "domeinen", "Minstens één domein is verplicht")
        bestand.domeinen.filterNot { it.matches(HOSTNAAM) }.forEach {
            violations += TenantFileViolation(Code.ONGELDIG_DOMEIN, naam, "domeinen", "Een domein is een hostnaam in kleine letters, zonder poort, trailing dot of IP-adres")
        }
    }

    private fun controleerFooter(
        naam: String,
        footer: ThemaFooter?,
        violations: MutableList<TenantFileViolation>,
    ) {
        footer?.links()?.forEach { (sleutel, url) ->
            if (!ThemaFooter.isGeldig(sleutel, url)) {
                val soort = if (sleutel == "telefoon") "een tel:-link" else "een https-link"
                violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, naam, "thema.footer.$sleutel", "Deze footerlink is $soort zonder spaties")
            }
        }
    }

    /**
     * Een verwijzing onder [TenantAsset.PAD] noemt een toegestaan bestand; met een assetmap bestaat het ook onder `<assetmap>/<oin>/` en is het
     * bruikbaar (type, grootte, inhoud, SVG zonder script). Een andere waarde (zoals een `data:`-URI) valt hier buiten. De melding noemt nooit een pad.
     */
    private fun controleerAsset(
        naam: String,
        oin: String,
        veld: String,
        waarde: String?,
        violations: MutableList<TenantFileViolation>,
    ) {
        val bestandsnaam = TenantAsset.naamUit(waarde) ?: return
        if (TenantAsset.contentType(bestandsnaam) == null) {
            violations += TenantFileViolation(Code.ASSET_ONGELDIG, naam, veld, "Tenant $oin: de naam of het type is niet toegestaan (PNG, JPEG, WebP of SVG, zonder padscheiders)")
            return
        }
        val map = assetmap ?: return
        try {
            TenantAsset.lees(bestandsnaam, oin, map)
        } catch (e: TenantAssetFout) {
            val code = if (e.soort == TenantAssetFout.Soort.ONTBREEKT) Code.ASSET_ONTBREEKT else Code.ASSET_ONGELDIG
            violations += TenantFileViolation(code, naam, veld, "Tenant $oin: ${e.message}")
        }
    }

    private fun controleerInlogmiddelen(
        naam: String,
        bestand: TenantBestand,
        violations: MutableList<TenantFileViolation>,
    ) {
        if (bestand.inlogmiddelen.isEmpty()) violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, naam, "inlogmiddelen", "Minstens één inlogmiddel is verplicht")
        if (bestand.omgevingstype != Omgevingstype.PRODUCTIE) return
        if (Inlogmiddel.GEBRUIKERSNAAM in bestand.inlogmiddelen) {
            violations += TenantFileViolation(Code.GEBRUIKERSNAAM_IN_PRODUCTIE, naam, "inlogmiddelen", "Gebruikersnaam en wachtwoord zijn niet toegestaan in een productieomgeving")
        }
        if (bestand.minimumNiveau < Betrouwbaarheidsniveau.SUBSTANTIEEL) {
            violations += TenantFileViolation(Code.MINIMUMNIVEAU_TE_LAAG_IN_PRODUCTIE, naam, "minimumNiveau", "In een productieomgeving is het minimumniveau minstens substantieel")
        }
    }

    private fun controleerKoppelingen(
        naam: String,
        bestand: TenantBestand,
        violations: MutableList<TenantFileViolation>,
    ) {
        bestand.koppelingen.forEach { (koppeling, definitie) ->
            definitie.regelovertredingen(koppeling, bestand.oin, bestand.omgevingstype).forEach { violations += it.alsViolation(naam) }
        }
    }

    private fun Regelovertreding.alsViolation(bestand: String) = TenantFileViolation(code, bestand, pad, bericht)

    /** Een module die een gemeentecode vraagt ([TenantModuleConfiguratie.vereistGemeentecode]) weigert een tenant zonder: fail-closed (#1042). */
    private fun controleerGemeentecode(
        naam: String,
        bestand: TenantBestand,
        gebonden: Map<String, Any>,
        violations: MutableList<TenantFileViolation>,
    ) {
        if (bestand.gemeentecode != null) return
        modules.modulesDieEenGemeentecodeVragen(bestand.koppelingen.keys, gebonden).forEach {
            violations += TenantFileViolation(Code.GEMEENTECODE_ONTBREEKT, naam, "gemeentecode", "Module '$it' vraagt om een gemeentecode (vier cijfers, tussen aanhalingstekens)")
        }
    }

    /** Bindt de ruwe `modules.<naam>` aan de configuratieklasse van de module en past de regels van de module toe. */
    private fun bindModules(
        naam: String,
        bestand: TenantBestand,
        violations: MutableList<TenantFileViolation>,
    ): Map<String, Any> =
        bestand.modules
            .mapNotNull { (module, ruw) ->
                val pad = "modules.$module"
                val spi = modules.configuratie(module) ?: return@mapNotNull null
                if (ruw == null) {
                    violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, naam, pad, "de configuratie van module '$module' is leeg")
                    return@mapNotNull null
                }
                val configuratie =
                    try {
                        mapper.convertValue(ruw, spi.klasse.java)
                    } catch (e: JacksonException) {
                        val veld = e.path.joinToString(".") { it.propertyName ?: "[]" }
                        violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, naam, if (veld.isEmpty()) pad else "$pad.$veld", "een waarde heeft niet de verwachte vorm")
                        return@mapNotNull null
                    }
                geheimVerwijzingen(configuratie, pad).filterNot { (_, verwijzing) -> verwijzing.valtOnder(bestand.oin) }.forEach { (geheimPad, _) ->
                    violations += buitenNaamruimte(geheimPad).alsViolation(naam)
                }
                modules.valideer(module, configuratie, ModuleContext(bestand.koppelingen.keys, authHeaders(bestand), bestand.koppelingen.mapValues { it.value.url })).forEach {
                    violations += TenantFileViolation(Code.MODULE_CONFIGURATIE_ONGELDIG, naam, "$pad.${it.pad}".trimEnd('.'), it.bericht)
                }
                module to configuratie
            }.toMap()

    private fun authHeaders(bestand: TenantBestand): Map<String, String> =
        bestand.koppelingen
            .mapNotNull { (naam, koppeling) ->
                koppeling.auth.headerNaam
                    ?.takeIf { koppeling.auth.type == TenantKoppelingAuthType.API_KEY }
                    ?.let { naam to it }
            }.toMap()

    /** De enige plek die de OIN van de tenant in het bericht zet van de overtredingen vanaf [vanaf] onder `authenticatie`, `koppelingen` en `modules` (story 14). */
    private fun metOin(
        violations: MutableList<TenantFileViolation>,
        vanaf: Int,
        oin: String?,
    ) {
        if (oin == null) return
        for (i in vanaf until violations.size) {
            val v = violations[i]
            if (v.pad?.startsWith("authenticatie") == true || v.pad?.startsWith("koppelingen") == true || v.pad?.startsWith("modules") == true) {
                violations[i] = v.copy(bericht = "Tenant $oin: ${v.bericht}")
            }
        }
    }

    /** De issuer is een absolute https-URL (http alleen in ontwikkeling) zonder userinfo, query, fragment of slot-slash. */
    private fun controleerAuthenticatie(
        naam: String,
        bestand: TenantBestand,
        violations: MutableList<TenantFileViolation>,
    ) {
        val authenticatie = bestand.authenticatie
        val ontwikkeling = bestand.omgevingstype == Omgevingstype.ONTWIKKELING
        if (!veiligeUrl(authenticatie.issuer, ontwikkeling, slotSlashToegestaan = false)) {
            violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, naam, "authenticatie.issuer", "De issuer is een absolute https-URL (http alleen in ontwikkeling) zonder gebruikersinformatie, query, fragment of slot-slash")
        }
        if (!sleutelbestandValtOnder(authenticatie.sleutelBestand, bestand.oin)) {
            violations += TenantFileViolation(Code.GEHEIM_VAN_ANDERE_TENANT, naam, "authenticatie.sleutelBestand", "Het sleutelbestand staat in een map met de OIN van deze tenant als pad-segment, en in geen andere OIN-map, zonder '..'")
        }
        authenticatie.interneBasisUrl?.let {
            if (!veiligeUrl(it, ontwikkeling, slotSlashToegestaan = false)) {
                violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, naam, "authenticatie.interneBasisUrl", "De interne basis-URL is een absolute https-URL (http alleen in ontwikkeling) zonder gebruikersinformatie, query, fragment of slot-slash")
            }
        }
    }

    private fun veiligeUrl(
        waarde: String,
        http: Boolean,
        slotSlashToegestaan: Boolean,
    ): Boolean {
        val uri = runCatching { java.net.URI(waarde) }.getOrNull() ?: return false
        val schemaOk = uri.scheme == "https" || (http && uri.scheme == "http")
        return schemaOk && !uri.host.isNullOrEmpty() && uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
            (slotSlashToegestaan || !uri.rawPath.orEmpty().endsWith("/"))
    }

    /**
     * Het sleutelbestand bestaat onder de map van de eigen tenant en is een bruikbare clientsleutel. De melding noemt veld en OIN,
     * nooit het pad of een sleuteldeel.
     */
    private fun controleerSleutelBestand(
        naam: String,
        tenant: TenantDefinition,
        sleutelmap: Path,
        violations: MutableList<TenantFileViolation>,
    ): RSAKey? {
        val oin = tenant.oin.value
        return try {
            ClientSleutelBestand.lees(ClientSleutelBestand.pad(tenant.authenticatie.sleutelBestand, oin, sleutelmap))
        } catch (e: ClientSleutelFout) {
            val code =
                when (e.soort) {
                    ClientSleutelFout.Soort.ONTBREEKT -> Code.SLEUTELBESTAND_ONTBREEKT
                    ClientSleutelFout.Soort.ONGELDIG -> Code.SLEUTELBESTAND_ONGELDIG
                    ClientSleutelFout.Soort.BUITEN_NAAMRUIMTE -> Code.GEHEIM_VAN_ANDERE_TENANT
                }
            violations += TenantFileViolation(code, naam, "authenticatie.sleutelBestand", "Tenant $oin: ${e.message}")
            null
        }
    }

    private fun controleerUniekeSleutels(
        tenants: List<Geladen>,
        violations: MutableList<TenantFileViolation>,
    ) {
        val kids = mutableMapOf<String, Geladen>()
        val duimafdrukken = mutableMapOf<String, Geladen>()
        tenants.forEach { tenant ->
            val sleutel = tenant.sleutel ?: return@forEach
            val oin = tenant.definition.oin.value
            kids.putIfAbsent(sleutel.keyID, tenant)?.let {
                violations += TenantFileViolation(Code.DUBBELE_KEYID, tenant.bestand, "authenticatie.sleutelBestand", "Tenant $oin: de keyId is al in gebruik in ${it.bestand}; elke tenant heeft een eigen clientsleutel")
            }
            duimafdrukken.putIfAbsent(sleutel.computeThumbprint().toString(), tenant)?.let {
                violations += TenantFileViolation(Code.DUBBELE_CLIENTSLEUTEL, tenant.bestand, "authenticatie.sleutelBestand", "Tenant $oin: dezelfde clientsleutel als in ${it.bestand}; elke tenant heeft een eigen sleutelpaar")
            }
        }
    }

    private fun controleerSessie(
        naam: String,
        sessie: Sessie,
        violations: MutableList<TenantFileViolation>,
    ) {
        if (!sessie.binnenGrenzen()) {
            violations += TenantFileViolation(Code.SESSIETIJD_BUITEN_GRENZEN, naam, "sessie", "Inactiviteit hoogstens 15 minuten, absoluut hoogstens 8 uur, inactiviteit niet langer dan absoluut, beide positief")
        }
    }

    private fun controleerOverTenants(
        tenants: List<Geladen>,
        violations: MutableList<TenantFileViolation>,
    ) {
        tenants.groupBy { it.definition.oin }.filterValues { it.size > 1 }.forEach { (oin, dubbel) ->
            violations += TenantFileViolation(Code.DUBBELE_OIN, dubbel[1].bestand, "oin", "OIN $oin staat ook in ${dubbel[0].bestand}")
        }
        controleerUniek(tenants, violations, Code.DUBBELE_ISSUER, "authenticatie.issuer", "Issuer") { it.definition.authenticatie.issuer }
        controleerUniekeSleutels(tenants, violations)
        val eigenaar = mutableMapOf<String, Geladen>()
        tenants.forEach { tenant ->
            tenant.definition.domeinen.distinct().forEach { domein ->
                val eerder = eigenaar.putIfAbsent(domein, tenant)
                if (eerder != null) {
                    violations += TenantFileViolation(Code.DUBBEL_DOMEIN, tenant.bestand, "domeinen", "Domein $domein staat ook in ${eerder.bestand}")
                }
            }
        }
    }

    private fun controleerUniek(
        tenants: List<Geladen>,
        violations: MutableList<TenantFileViolation>,
        code: Code,
        pad: String,
        soort: String,
        waarde: (Geladen) -> String,
    ) {
        val eerder = mutableMapOf<String, Geladen>()
        tenants.forEach { tenant ->
            val ander = eerder.putIfAbsent(waarde(tenant), tenant)
            if (ander != null) {
                // de waarde zelf staat bewust niet in de melding: een pad of issuer kan een geheim verraden
                violations += TenantFileViolation(code, tenant.bestand, pad, "$soort wordt al gebruikt in ${ander.bestand}; elke tenant heeft een eigen waarde")
            }
        }
    }

    private fun parse(
        pad: Path,
        violations: MutableList<TenantFileViolation>,
    ): Map<String, Any?>? {
        val naam = pad.fileName.toString()
        val tekst =
            try {
                Files.readString(pad)
            } catch (e: java.io.IOException) {
                violations += TenantFileViolation(Code.ONLEESBAAR, naam, null, "Het bestand is niet te lezen")
                return null
            }
        return when (val inhoud = leesRuweInhoud(tekst)) {
            is RuweInhoud.Waarden -> {
                inhoud.waarden
            }

            is RuweInhoud.Geweigerd -> {
                violations += TenantFileViolation(inhoud.code, naam, null, inhoud.bericht)
                null
            }
        }
    }

    /** Controleert de ruwe waarde tegen het schema: onbekende en ontbrekende eigenschappen, en de vorm van elke waarde. */
    private fun controleerEigenschappen(
        knoop: SchemaKnoop.Object,
        waarde: Map<String, Any?>,
        pad: String,
        bestand: String,
        violations: MutableList<TenantFileViolation>,
        verplicht: Boolean,
    ) {
        waarde.forEach { (sleutel, inhoud) ->
            val eigenschapPad = if (pad.isEmpty()) sleutel else "$pad.$sleutel"
            val eigenschap = knoop.eigenschappen[sleutel]
            if (eigenschap == null) {
                violations += TenantFileViolation(Code.ONBEKENDE_EIGENSCHAP, bestand, eigenschapPad, "Onbekende eigenschap; het tenantbestand bevat alleen de eigenschappen uit het schema")
            } else {
                controleerKnoop(eigenschap.knoop, inhoud, eigenschapPad, bestand, violations, verplicht)
            }
        }
        if (verplicht) {
            knoop.eigenschappen.filter { (sleutel, eigenschap) -> eigenschap.verplicht && waarde[sleutel] == null }.keys.forEach {
                violations += TenantFileViolation(Code.VERPLICHTE_WAARDE_ONTBREEKT, bestand, if (pad.isEmpty()) it else "$pad.$it", "Verplichte waarde ontbreekt")
            }
        }
    }

    private fun controleerKnoop(
        knoop: SchemaKnoop,
        inhoud: Any?,
        pad: String,
        bestand: String,
        violations: MutableList<TenantFileViolation>,
        verplicht: Boolean,
    ) {
        val goed =
            when (knoop) {
                is SchemaKnoop.Object -> {
                    if (inhoud is Map<*, *> && inhoud.keys.all { it is String }) {
                        @Suppress("UNCHECKED_CAST")
                        controleerEigenschappen(knoop, inhoud as Map<String, Any?>, pad, bestand, violations, verplicht)
                        true
                    } else {
                        inhoud == null
                    }
                }

                is SchemaKnoop.Lijst -> {
                    if (inhoud is List<*>) {
                        inhoud.forEach { controleerKnoop(knoop.items, it, "$pad[]", bestand, violations, verplicht) }
                        true
                    } else {
                        inhoud == null
                    }
                }

                is SchemaKnoop.Tekst -> {
                    inhoud == null || inhoud is String
                }

                SchemaKnoop.Duur -> {
                    inhoud == null || inhoud is String
                }

                is SchemaKnoop.Sleutelmap -> {
                    if (inhoud is Map<*, *> && inhoud.keys.all { it is String }) {
                        inhoud.forEach { (sleutel, waarde) -> controleerKnoop(knoop.waarde, waarde, "$pad.$sleutel", bestand, violations, verplicht) }
                        true
                    } else {
                        inhoud == null
                    }
                }

                SchemaKnoop.Booleaans -> {
                    inhoud == null || inhoud is Boolean
                }

                SchemaKnoop.Geheel -> {
                    inhoud == null || inhoud is Int || inhoud is Long || inhoud is BigInteger
                }
            }
        if (!goed) {
            violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, bestand, pad, "Een waarde heeft niet de verwachte vorm")
        } else if (knoop is SchemaKnoop.Tekst && knoop.geheimVerwijzing && inhoud is String && !inhoud.matches(GEHEIMVERWIJZING)) {
            violations += TenantFileViolation(Code.GEHEIM_NIET_ALS_VERWIJZING, bestand, pad, "Een geheim staat nooit in het tenantbestand: geef de naam van het geheim in de secret store op")
        } else if (knoop is SchemaKnoop.Tekst && knoop.opsomming != null && inhoud is String && inhoud !in knoop.opsomming) {
            violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, bestand, pad, "Geen toegestane waarde (toegestaan: ${knoop.opsomming.joinToString()})")
        } else if (knoop is SchemaKnoop.Tekst && knoop.opsomming == null && inhoud is String && inhoud.isBlank()) {
            violations += TenantFileViolation(Code.ONGELDIGE_WAARDE, bestand, pad, "Een lege waarde is niet toegestaan")
        }
    }

    /** Weigert in de gedeelde basis elke eigenschap die bij één tenant hoort: een [GeheimVerwijzing] of een [NietErfbaar] eigenschap (story 11). */
    private fun controleerNietErfbaar(
        knoop: SchemaKnoop,
        waarde: Any?,
        pad: String,
        bestand: String,
        violations: MutableList<TenantFileViolation>,
    ) {
        when (knoop) {
            is SchemaKnoop.Object -> {
                (waarde as? Map<*, *>)?.forEach { (sleutel, inhoud) ->
                    val eigenschap = knoop.eigenschappen[sleutel as? String] ?: return@forEach
                    val eigenschapPad = if (pad.isEmpty()) "$sleutel" else "$pad.$sleutel"
                    if (eigenschap.nietErfbaar && inhoud != null) {
                        violations += TenantFileViolation(Code.NIET_ERFBARE_WAARDE_IN_BASIS, bestand, eigenschapPad, "Dit hoort bij één tenant en kan niet uit de gedeelde basis komen")
                    } else {
                        controleerNietErfbaar(eigenschap.knoop, inhoud, eigenschapPad, bestand, violations)
                    }
                }
            }

            is SchemaKnoop.Sleutelmap -> {
                (waarde as? Map<*, *>)?.forEach { (sleutel, inhoud) -> controleerNietErfbaar(knoop.waarde, inhoud, "$pad.$sleutel", bestand, violations) }
            }

            is SchemaKnoop.Lijst -> {
                (waarde as? List<*>)?.forEach { controleerNietErfbaar(knoop.items, it, "$pad[]", bestand, violations) }
            }

            // Een verwijzing als item van een lijst of waarde van een map heeft geen eigenschap die niet-erfbaar kan zijn: de knoop zelf telt.
            is SchemaKnoop.Tekst -> {
                if (knoop.geheimVerwijzing && waarde != null) {
                    violations += TenantFileViolation(Code.NIET_ERFBARE_WAARDE_IN_BASIS, bestand, pad, "Dit hoort bij één tenant en kan niet uit de gedeelde basis komen")
                }
            }

            else -> {}
        }
    }

    private class Geladen(
        val bestand: String,
        val definition: TenantDefinition,
        val sleutel: RSAKey? = null,
    )

    companion object {
        private const val BASIS = "base"

        /** Eigenschappen die bij precies één tenant horen en dus nooit uit de gedeelde basis komen; credentials en sleutels volgen uit [GeheimVerwijzing] en [NietErfbaar]. */
        private val NIET_ERFBAAR = listOf("oin", "naam", "gemeentecode", "domeinen")

        private val GEMEENTECODE = Regex(Gemeentecode.PATROON)
        private val GEHEIMVERWIJZING = Regex(GeheimVerwijzing.PATROON)
        private val HOSTNAAM = Regex(TenantSchemaModel.HOSTNAAM_PATROON)

        private val mapper = JsonMapper.builder().addModule(KotlinModule.Builder().build()).build()
    }
}