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
package nl.nlportal.configuratiereferentie

import com.google.devtools.ksp.getDeclaredProperties
import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSDeclaration
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.symbol.KSTypeAlias
import com.google.devtools.ksp.symbol.Modifier
import com.google.devtools.ksp.symbol.Origin

class ReferentieProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor = ReferentieProcessor(environment.codeGenerator, environment.logger, environment.options)
}

/**
 * Leest de KDoc van configuratieklassen en schrijft per Gradle-module een [ModuleBron] naar [ModuleBron.RESOURCE] (ADR 0038).
 *
 * Beginpunten zijn de configuratieklasse van elke `TenantModuleConfiguratie<T>` in de bron van de module (`T`) en de klassen in de
 * KSP-optie `referentie.wortels` (kommalijst; core zet hier `TenantBestand`). Vanaf daar volgt de processor de typen van de
 * constructorvelden, zolang ze in de bron van dezelfde module staan.
 *
 * Opties: `referentie.wortels`, `referentie.kdocVerplicht` (`true` maakt een veld zonder KDoc een fout; standaard een waarschuwing).
 */
class ReferentieProcessor(
    private val codeGenerator: CodeGenerator,
    private val logger: KSPLogger,
    private val opties: Map<String, String>,
) : SymbolProcessor {
    private val klassen = linkedMapOf<String, KlasseBron>()
    private val enums = linkedMapOf<String, EnumBron>()
    private val zonderKdoc = sortedMapOf<String, List<String>>()

    override fun process(resolver: Resolver): List<KSAnnotated> {
        val wortels = mutableListOf<KSClassDeclaration>()
        opties[OPTIE_WORTELS].orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { naam ->
            wortels += resolver.getClassDeclarationByName(resolver.getKSNameFromString(naam)) ?: error("Wortelklasse $naam bestaat niet")
        }
        resolver.getNewFiles().flatMap { it.declarations }.filterIsInstance<KSClassDeclaration>().forEach { klasse ->
            configuratieklasse(klasse)?.let { wortels += it }
        }
        wortels.forEach(::beschrijf)
        return emptyList()
    }

    /** De `T` van een klasse die `TenantModuleConfiguratie<T>` implementeert, of `null`. */
    private fun configuratieklasse(klasse: KSClassDeclaration): KSClassDeclaration? =
        klasse.superTypes
            .map { it.resolve() }
            .firstOrNull { it.declaration.qualifiedName?.asString() == REGISTRATIE }
            ?.arguments
            ?.firstOrNull()
            ?.type
            ?.resolve()
            ?.declaration as? KSClassDeclaration

    private fun beschrijf(klasse: KSClassDeclaration) {
        val naam = klasse.qualifiedName?.asString() ?: return
        // Een klasse uit een andere module is een classfile zonder KDoc: die beschrijft de processor van die module.
        if (klasse.origin != Origin.KOTLIN || naam in klassen || naam in enums) return
        if (klasse.classKind == ClassKind.ENUM_CLASS) {
            enums[naam] =
                EnumBron(
                    naam,
                    klasse.declarations
                        .filterIsInstance<KSClassDeclaration>()
                        .filter { it.classKind == ClassKind.ENUM_ENTRY }
                        .map { EnumWaardeBron(it.simpleName.asString(), tekst(it.docString)) }
                        .toList(),
                )
            return
        }
        val constructor = klasse.primaryConstructor ?: return
        // Plaatsvervanger tegen een lus bij verwijzingen naar zichzelf; de echte inhoud volgt hieronder.
        klassen[naam] = KlasseBron(naam, tekst(klasse.docString), emptyList())
        // De KDoc staat op de property, niet op de constructorparameter (KSP geeft de parameter geen docString).
        val properties = klasse.getDeclaredProperties().associateBy { it.simpleName.asString() }
        val velden =
            constructor.parameters.mapNotNull { parameter ->
                val veldNaam = parameter.name?.asString() ?: return@mapNotNull null
                val type = parameter.type.resolve()
                VeldBron(
                    naam = veldNaam,
                    type = type(type),
                    verplicht = !type.isMarkedNullable && !parameter.hasDefault,
                    heeftStandaard = parameter.hasDefault,
                    nietErfbaar = parameter.annotations.any { it.shortName.asString() == NIET_ERFBAAR },
                    omschrijving = tekst(properties[veldNaam]?.docString),
                )
            }
        klassen[naam] = KlasseBron(naam, tekst(klasse.docString), velden)
        velden
            .filter { it.omschrijving == null }
            .map { it.naam }
            .takeIf { it.isNotEmpty() }
            ?.let { zonderKdoc[naam] = it }
    }

    private fun type(type: KSType): TypeBron {
        val declaratie = alias(type.declaration)
        val naam = declaratie.qualifiedName?.asString()
        val argumenten = type.arguments.map { it.type?.resolve() }
        return when {
            naam == "kotlin.String" || naam == "java.net.URI" || naam == "java.net.URL" -> {
                TypeBron(Soort.STRING)
            }

            // Een vrije structuur (`Map<String, Any?>`): geen klasse om in te duiken.
            naam == "kotlin.Any" -> {
                TypeBron(Soort.OBJECT)
            }

            naam in GETALLEN -> {
                TypeBron(Soort.GETAL)
            }

            // KSP ziet een value class uit een andere module als gewone classfile (zonder VALUE-modifier): die twee van core staan hier vast.
            naam in WAARDEKLASSEN -> {
                TypeBron(Soort.STRING)
            }

            naam == "kotlin.Boolean" -> {
                TypeBron(Soort.BOOLEAN)
            }

            naam == "java.time.Duration" || naam == "kotlin.time.Duration" -> {
                TypeBron(Soort.DUUR)
            }

            naam in LIJSTEN -> {
                TypeBron(Soort.LIJST, element = argumenten.firstOrNull()?.let(::type) ?: TypeBron(Soort.OBJECT))
            }

            naam in MAPPEN -> {
                TypeBron(Soort.MAP, sleutel = argumenten.getOrNull(0)?.let(::type) ?: TypeBron(Soort.STRING), waarde = argumenten.getOrNull(1)?.let(::type) ?: TypeBron(Soort.OBJECT))
            }

            declaratie is KSClassDeclaration && declaratie.classKind == ClassKind.ENUM_CLASS -> {
                TypeBron(Soort.ENUM, klasse = naam).also { beschrijf(declaratie) }
            }

            // Een value class (`Oin`, `GeheimVerwijzing`) staat in het tenantbestand als zijn ene waarde.
            declaratie is KSClassDeclaration && Modifier.VALUE in declaratie.modifiers -> {
                declaratie.primaryConstructor
                    ?.parameters
                    ?.singleOrNull()
                    ?.type
                    ?.resolve()
                    ?.let(::type) ?: TypeBron(Soort.STRING)
            }

            declaratie is KSClassDeclaration && declaratie.classKind == ClassKind.CLASS && declaratie.primaryConstructor != null -> {
                TypeBron(Soort.OBJECT, klasse = naam).also { beschrijf(declaratie) }
            }

            else -> {
                TypeBron(Soort.OBJECT)
            }
        }
    }

    private fun alias(declaratie: KSDeclaration): KSDeclaration = if (declaratie is KSTypeAlias) alias(declaratie.type.resolve().declaration) else declaratie

    /** De KDoc zonder regelafbrekingen en inspringing, zodat de tekst stabiel is bij herformatteren; `null` bij een lege KDoc. */
    private fun tekst(doc: String?): String? =
        doc
            ?.lines()
            ?.joinToString(" ") { it.trim() }
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    override fun finish() {
        if (klassen.isEmpty() && enums.isEmpty()) return
        zonderKdoc.forEach { (klasse, velden) ->
            val melding = "Configuratieklasse $klasse: geen KDoc bij ${velden.joinToString(", ")}"
            if (opties[OPTIE_KDOC_VERPLICHT] == "true") logger.error(melding) else logger.warn(melding)
        }
        val bron = ModuleBron(klassen.values.toList(), enums.values.toList())
        codeGenerator
            .createNewFile(Dependencies.ALL_FILES, "META-INF/nl-portal", "configuratie-klassen", "json")
            .use { it.write(bron.naarJson().toByteArray(Charsets.UTF_8)) }
    }

    companion object {
        const val OPTIE_WORTELS = "referentie.wortels"
        const val OPTIE_KDOC_VERPLICHT = "referentie.kdocVerplicht"
        private const val REGISTRATIE = "nl.nlportal.core.tenancy.TenantModuleConfiguratie"
        private const val NIET_ERFBAAR = "NietErfbaar"
        private val WAARDEKLASSEN = setOf("nl.nlportal.core.tenancy.GeheimVerwijzing", "nl.nlportal.core.tenancy.Oin")
        private val GETALLEN =
            setOf("kotlin.Int", "kotlin.Long", "kotlin.Short", "kotlin.Byte", "kotlin.Double", "kotlin.Float", "java.math.BigDecimal", "java.math.BigInteger")
        private val LIJSTEN = setOf("kotlin.collections.List", "kotlin.collections.Set", "kotlin.collections.Collection", "kotlin.collections.Iterable")
        private val MAPPEN = setOf("kotlin.collections.Map")
    }
}