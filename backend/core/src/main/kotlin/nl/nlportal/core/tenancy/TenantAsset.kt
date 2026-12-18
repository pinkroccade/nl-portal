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

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException
import org.xml.sax.SAXException

/** Waarom een tenant-asset niet bruikbaar is. De melding noemt nooit een pad of bestandsnaam; de aanroeper voegt veld en OIN toe. */
class TenantAssetFout(
    val soort: Soort,
    message: String,
) : RuntimeException(message) {
    enum class Soort { ONTBREEKT, TE_GROOT, ONGELDIG }
}

/** De gevalideerde inhoud van een tenant-asset met het content-type dat bij de (gecontroleerde) extensie hoort. */
class TenantAssetInhoud(
    val bytes: ByteArray,
    val contentType: String,
)

/**
 * Een bestand uit de assetmap (`nl-portal.assetmap`, bijvoorbeeld een gemounte ConfigMap): per tenant een map met de OIN als naam.
 * `thema.logo` en `thema.favicon` verwijzen ernaar als `/api/public/tenant-assets/<naam>`. Eén bron voor de opstartcontrole van de
 * loader en voor het endpoint, zodat het endpoint nooit iets serveert wat de loader zou weigeren.
 *
 * Toegestaan: PNG, JPEG, WebP en SVG tot [MAX_BYTES], met een inhoud die bij de extensie past, een naam zonder padscheiders en een echt pad
 * (symlinks opgelost) onder de map van de eigen tenant. Een SVG heeft geen script, event handler, externe verwijzing of DOCTYPE.
 */
object TenantAsset {
    const val ASSETMAP = "nl-portal.assetmap"
    const val PAD = "/api/public/tenant-assets/"
    const val MAX_BYTES = 256 * 1024

    private val NAAM = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$")
    private val TYPEN = mapOf("png" to "image/png", "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "webp" to "image/webp", "svg" to "image/svg+xml")

    /** De bestandsnaam waarnaar [verwijzing] onder het vaste pad wijst, of `null` als dit geen verwijzing naar een tenant-asset is (bijvoorbeeld een `data:`-URI). */
    fun naamUit(verwijzing: String?): String? = verwijzing?.takeIf { it.startsWith(PAD) }?.removePrefix(PAD)

    /** De vorm van [naam]: een toegestane naam met een toegestane extensie; het content-type, of `null`. Raakt het bestandssysteem niet. */
    fun contentType(naam: String): String? {
        if (!NAAM.matches(naam) || ".." in naam || '.' !in naam) return null
        return TYPEN[naam.substringAfterLast('.').lowercase(Locale.ROOT)]
    }

    /** Leest en toetst [naam] uit `<assetmap>/<oin>/`; een fout bevat nooit het pad. */
    fun lees(
        naam: String,
        oin: String,
        assetmap: Path,
    ): TenantAssetInhoud {
        val contentType = contentType(naam) ?: throw fout(TenantAssetFout.Soort.ONGELDIG, "de naam of het type is niet toegestaan (PNG, JPEG, WebP of SVG, zonder padscheiders)")
        val eigenMap =
            try {
                assetmap.resolve(oin).toRealPath()
            } catch (e: IOException) {
                throw fout(TenantAssetFout.Soort.ONTBREEKT, "de map van de tenant ontbreekt onder de assetmap")
            }
        val echt =
            try {
                eigenMap.resolve(naam).toRealPath()
            } catch (e: IOException) {
                throw fout(TenantAssetFout.Soort.ONTBREEKT, "het bestand ontbreekt of is niet te lezen")
            }
        if (!echt.startsWith(eigenMap)) throw fout(TenantAssetFout.Soort.ONGELDIG, "het bestand ligt niet in de map van deze tenant onder de assetmap")
        if (!Files.isRegularFile(echt)) throw fout(TenantAssetFout.Soort.ONTBREEKT, "het bestand is geen bestand")
        val bytes =
            try {
                Files.newInputStream(echt).use { it.readNBytes(MAX_BYTES + 1) }
            } catch (e: IOException) {
                throw fout(TenantAssetFout.Soort.ONTBREEKT, "het bestand is niet te lezen")
            }
        if (bytes.size > MAX_BYTES) throw fout(TenantAssetFout.Soort.TE_GROOT, "het bestand is groter dan $MAX_BYTES bytes")
        if (!inhoudKlopt(contentType, bytes)) throw fout(TenantAssetFout.Soort.ONGELDIG, "de inhoud past niet bij het type of is niet toegestaan")
        return TenantAssetInhoud(bytes, contentType)
    }

    private fun fout(
        soort: TenantAssetFout.Soort,
        bericht: String,
    ) = TenantAssetFout(soort, bericht)

    private fun inhoudKlopt(
        contentType: String,
        bytes: ByteArray,
    ): Boolean =
        when (contentType) {
            "image/png" -> bytes.begintMet(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
            "image/jpeg" -> bytes.begintMet(0xFF, 0xD8, 0xFF)
            "image/webp" -> bytes.size >= 12 && bytes.begintMet('R'.code, 'I'.code, 'F'.code, 'F'.code) && String(bytes, 8, 4, Charsets.ISO_8859_1) == "WEBP"
            else -> veiligeSvg(bytes)
        }

    private fun ByteArray.begintMet(vararg kop: Int) = size >= kop.size && kop.indices.all { this[it] == kop[it].toByte() }

    private val SVG_NAAMRUIMTE = "http://www.w3.org/2000/svg"
    private val VERBODEN_ELEMENTEN = setOf("script", "foreignobject", "iframe", "embed", "object", "handler", "listener")
    private val ANIMATIES = setOf("set", "animate", "animatetransform", "animatemotion")
    private val URL = Regex("url\\(\\s*['\"]?\\s*([^)'\"\\s]*)", RegexOption.IGNORE_CASE)

    /**
     * Een SVG is bruikbaar als hij goed gevormd is zonder DOCTYPE (geen entiteiten of externe DTD) en processing instructions, met een
     * SVG-wortel en alleen SVG-elementen, zonder script, event handlers, animaties van een verwijzing, `javascript:` en met alleen
     * verwijzingen (`href`, `url()`) naar een element in het eigen bestand (`#id`); `@import` en CSS-escapes zijn niet toegestaan.
     */
    private fun veiligeSvg(bytes: ByteArray): Boolean =
        try {
            val factory =
                DocumentBuilderFactory.newInstance().apply {
                    isNamespaceAware = true
                    isXIncludeAware = false
                    isExpandEntityReferences = false
                    setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                    setFeature("http://xml.org/sax/features/external-general-entities", false) // NOSONAR: naam van een XML-parserfeature, geen netwerkverbinding
                    setFeature("http://xml.org/sax/features/external-parameter-entities", false) // NOSONAR: naam van een XML-parserfeature, geen netwerkverbinding
                    setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
                    setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
                }
            val document = factory.newDocumentBuilder().apply { setEntityResolver { _, _ -> throw SAXException("geen externe entiteiten") } }.parse(ByteArrayInputStream(bytes))
            val wortel = document.documentElement
            val nodes = document.childNodes
            wortel.namespaceURI == SVG_NAAMRUIMTE && wortel.localName == "svg" &&
                (0 until nodes.length).none { nodes.item(it).nodeType == Node.PROCESSING_INSTRUCTION_NODE } &&
                veiligElement(wortel)
        } catch (e: SAXException) {
            false
        } catch (e: IOException) {
            false
        } catch (e: ParserConfigurationException) {
            false
        }

    private fun veiligElement(element: Element): Boolean {
        val naam = element.localName.lowercase(Locale.ROOT)
        if (element.namespaceURI != SVG_NAAMRUIMTE || naam in VERBODEN_ELEMENTEN) return false
        val attributen = element.attributes
        for (i in 0 until attributen.length) {
            val attribuut = attributen.item(i)
            val attribuutNaam = (attribuut.localName ?: attribuut.nodeName).lowercase(Locale.ROOT)
            val waarde = attribuut.nodeValue.orEmpty()
            if (attribuut.nodeName.startsWith("xmlns")) continue
            if (attribuutNaam.startsWith("on")) return false
            if (attribuutNaam == "href" && !waarde.trim().startsWith("#")) return false
            if (naam in ANIMATIES && attribuutNaam == "attributename" && "href" in waarde.lowercase(Locale.ROOT)) return false
            if (!veiligeWaarde(waarde, css = attribuutNaam == "style")) return false
        }
        val kinderen = element.childNodes
        for (i in 0 until kinderen.length) {
            val kind = kinderen.item(i)
            when (kind.nodeType) {
                Node.ELEMENT_NODE -> if (!veiligElement(kind as Element)) return false
                Node.PROCESSING_INSTRUCTION_NODE -> return false
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> if (naam == "style" && !veiligeWaarde(kind.nodeValue.orEmpty(), css = true)) return false
            }
        }
        return true
    }

    private fun veiligeWaarde(
        waarde: String,
        css: Boolean,
    ): Boolean {
        val klein = waarde.lowercase(Locale.ROOT)
        if ("javascript:" in klein || "expression(" in klein || "@import" in klein) return false
        if (css && '\\' in waarde) return false
        return URL.findAll(waarde).all { it.groupValues[1].startsWith("#") }
    }
}