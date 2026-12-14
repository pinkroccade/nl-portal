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
package nl.nlportal.architecture

import nl.nlportal.core.modulegate.ModuleFlag

/** Een aanroep `register.current(<module>, ..)` in een bronbestand; [module] is `null` als het eerste argument niet tot een tekst te herleiden is. */
data class StatusAanroep(
    val bestand: String,
    val expressie: String,
    val module: String?,
)

/**
 * De volledigheidscontrole van de modulebronnen (#1189, vervolg op #1175): de modulenaam waaronder een koppeling zijn status vastlegt is het eerste
 * argument van `KoppelingRegister.current(module, ..)`, en de frontend leest die status alleen via `ModuleFlag.bronnen`. Een naam die in geen
 * enkele `ModuleFlag` staat is een storing die niemand ziet; een bron in een `ModuleFlag` die nergens wordt vastgelegd is een dode verwijzing.
 *
 * De controle leest de bronteksten (net als [Foutcodes]), omdat ArchUnit de argumenten van een aanroep niet kent en de compiler constanten inlinet.
 * Hij herleidt het eerste argument als tekst tussen aanhalingstekens, een `const val` in hetzelfde bestand (`MODULE`) of een gekwalificeerde
 * `const val` (`Klasse.NAAM`), ook via andere constanten. Alles wat hij niet kan herleiden is zelf een overtreding: de controle faalt dicht.
 */
object KoppelingBronnen {
    private val aanroep = Regex("""\bcurrent\(\s*([^,)\n]+?)\s*[,)]""")
    private val constante = Regex("""\bconst\s+val\s+(\w+)\s*(?::\s*String)?\s*=\s*("[^"\n]*"|[\w.]+)""")
    private val declaratie = Regex("""\b(?:object|class|interface)\s+(\w+)""")
    private val tekst = Regex(""""([^"$\\]*)"""")
    private val blokcommentaar = Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)
    private val regelcommentaar = Regex("""(?m)(?<!:)//.*$""")

    private data class Const(
        val bestand: String,
        val eigenaars: Set<String>,
        val naam: String,
        val rechts: String,
    )

    private fun schoon(bron: String) = bron.replace(blokcommentaar, "").replace(regelcommentaar, "")

    /** Alle `current(..)`-aanroepen met argument in de bestanden die `KoppelingRegister` noemen; [bronnen] is bestandsnaam naar tekst. */
    fun aanroepen(bronnen: Map<String, String>): List<StatusAanroep> {
        val schoon = bronnen.mapValues { schoon(it.value) }
        val constanten =
            schoon.flatMap { (bestand, inhoud) ->
                constante.findAll(inhoud).map { m ->
                    Const(bestand, declaratie.findAll(inhoud).map { it.groupValues[1] }.toSet(), m.groupValues[1], m.groupValues[2].trim())
                }
            }

        fun herleid(
            expressie: String,
            bestand: String,
            diepte: Int = 0,
        ): String? {
            if (diepte > 5) return null
            tekst.matchEntire(expressie)?.let { return it.groupValues[1] }
            val delen = expressie.split('.')
            if (delen.any { it.isEmpty() || !it.all { c -> c.isLetterOrDigit() || c == '_' } }) return null
            val naam = delen.last()
            val kandidaten =
                if (delen.size >= 2) {
                    constanten.filter { it.naam == naam && delen[delen.size - 2] in it.eigenaars }
                } else {
                    constanten.filter { it.naam == naam && it.bestand == bestand }.ifEmpty { constanten.filter { it.naam == naam } }
                }
            val gekozen = kandidaten.singleOrNull() ?: return null
            return herleid(gekozen.rechts, gekozen.bestand, diepte + 1)
        }

        return schoon
            .filter { (_, inhoud) -> "KoppelingRegister" in inhoud }
            .flatMap { (bestand, inhoud) ->
                aanroep.findAll(inhoud).filter { ":" !in it.groupValues[1] }.map { StatusAanroep(bestand, it.groupValues[1], herleid(it.groupValues[1], bestand)) }
            }
    }

    /**
     * De overtredingen (leeg is goed).
     *
     * @param zonderModuleflag modulenamen die bewust in geen `ModuleFlag` staan, met de reden. Een ingang die toch in een `ModuleFlag` staat, of
     * die niemand meer vastlegt, is verouderd en telt ook als overtreding: de lijst kan alleen korter worden.
     */
    fun overtredingen(
        aanroepen: List<StatusAanroep>,
        flags: List<ModuleFlag>,
        zonderModuleflag: Map<String, String> = emptyMap(),
    ): List<String> {
        val vastgelegd = aanroepen.mapNotNull { it.module }.toSet()
        val bronnen = flags.flatMap { it.bronnen }.toSet()
        val onherleidbaar =
            aanroepen.filter { it.module == null }.map { "${it.bestand}: het eerste argument van current(${it.expressie}, ..) is niet tot een modulenaam te herleiden; gebruik een const val of een tekst" }
        val zonderBron =
            aanroepen
                .filter { it.module != null && it.module !in bronnen && it.module !in zonderModuleflag }
                .map { "${it.bestand}: current(${it.expressie}) legt de status vast onder '${it.module}', maar die naam staat in geen ModuleFlag.bronnen" }
                .distinct()
        val dood =
            flags.flatMap { flag -> flag.bronnen.filter { it !in vastgelegd }.map { "ModuleFlag '${flag.module}' noemt bron '$it', maar geen register.current legt een status onder die naam vast" } }
        val verouderd =
            zonderModuleflag.keys.filter { it in bronnen || it !in vastgelegd }.map { "'$it' staat op de lijst zonder ModuleFlag maar is niet meer nodig: haal hem van de lijst" }
        return onherleidbaar + zonderBron + dood + verouderd
    }

    /** Modulenamen die status vastleggen zonder eigen `ModuleFlag`, met de reden. Alleen korter worden. */
    val ZONDER_MODULEFLAG: Map<String, String> =
        mapOf(
            "verificatie" to "geen eigen modulegate: de koppeling hangt aan de GraphQL-mutaties van verificatie en de frontend toont er geen moduleregel voor (bewust buiten #1189 gelaten)",
        )
}