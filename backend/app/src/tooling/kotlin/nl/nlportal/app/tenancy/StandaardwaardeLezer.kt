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
package nl.nlportal.app.tenancy

import nl.nlportal.core.tenancy.GeheimVerwijzing
import nl.nlportal.core.tenancy.NietErfbaar
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.tenancy.TenantbestandWaarde
import java.time.Duration
import kotlin.reflect.KClass
import kotlin.reflect.KFunction
import kotlin.reflect.KType
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor

/**
 * Leest de standaardwaarde van de velden van een configuratieklasse uit een runtime-instantie (ADR 0038 besluit 2, #1369): de klasse
 * wordt gebouwd met alleen de verplichte velden, de standaard is wat de overige velden dan hebben. KSP levert alleen of een veld een
 * standaard heeft; deze stap levert de waarde, zodat code, referentie, schema en docs één bron hebben. Build-tooling in de source set
 * `tooling` van :app; core bevat dit niet.
 *
 * Een standaard komt alleen terug als ze betrouwbaar is. Er ontbreekt er een bij:
 * - een object als standaard (de velden daarin hebben hun eigen standaard); een standaard die `null` is staat er als `null` (niet ingesteld);
 * - een standaard die van een ander veld afhangt: de klasse wordt twee keer gebouwd met verschillende waarden voor de verplichte velden
 *   en een standaard die dan verschilt is niet vast. De dummywaarden verschillen ook in lengte en teken ("a" en "bbb", 1 en -7, een lege en een gevulde lijst),
 *   zodat een afgeleide lengte of vergelijking opvalt; een afleiding die voor beide dummywaarden gelijk uitvalt (bijvoorbeeld "is de duur positief") niet;
 * - een [NietErfbaar] veld en een [GeheimVerwijzing]: een tenantwaarde of geheim komt nooit in het artefact;
 * - een klasse die niet te bouwen is (bijvoorbeeld door een controle in `init`).
 *
 * Een standaard die uit de omgeving komt (systeemeigenschap, omgevingsvariabele, klok) is niet te herkennen: gebruik die niet in een
 * configuratieklasse van het tenantbestand.
 */
object StandaardwaardeLezer {
    /** De klasse met naam [klasse] (Kotlin-notatie `a.B.C`), of een lege map als ze niet te laden is. */
    fun lees(
        klasse: String,
        classLoader: ClassLoader,
    ): Map<String, Any?> = ConfiguratieReferentieGenerator.laad(klasse, classLoader)?.kotlin?.let { lees(it) } ?: emptyMap()

    /**
     * Per veldnaam de standaardwaarde als JSON-waarde; een veld waarvan de standaard `null` is (niet ingesteld) staat erin met waarde
     * `null`, een veld zonder betrouwbare standaard ontbreekt.
     */
    fun lees(klasse: KClass<*>): Map<String, Any?> {
        val constructor = klasse.primaryConstructor ?: return emptyMap()
        val eerste = bouw(constructor, Variant.EERSTE) ?: return emptyMap()
        val tweede = bouw(constructor, Variant.TWEEDE) ?: return emptyMap()
        val eigenschappen = klasse.memberProperties.associateBy { it.name }
        return constructor.parameters
            .filter { it.isOptional && it.findAnnotation<NietErfbaar>() == null && !geheim(it.type) }
            .mapNotNull { parameter ->
                val naam = checkNotNull(parameter.name)
                val eigenschap = eigenschappen[naam] ?: return@mapNotNull null
                val ruw = waarde(klasse, naam) { eigenschap.getter.call(eerste) }
                val a = if (ruw == null) NietIngesteld else json(ruw) ?: return@mapNotNull null
                val b = waarde(klasse, naam) { eigenschap.getter.call(tweede) }.let { if (it == null) NietIngesteld else json(it) }
                if (a == b) naam to (a.takeUnless { it === NietIngesteld }) else null
            }.toMap()
    }

    private object NietIngesteld

    /** Leest een veld; een veld dat niet leesbaar is (bijvoorbeeld een `private val`) is een fout in de configuratieklasse, geen reden om stil te zwijgen. */
    private fun waarde(
        klasse: KClass<*>,
        veld: String,
        lees: () -> Any?,
    ): Any? =
        try {
            lees()
        } catch (e: Exception) {
            throw IllegalStateException("${klasse.qualifiedName}.$veld: de standaard is niet te lezen; maak het constructorveld een publieke `val` (${e.javaClass.simpleName})", e)
        }

    private fun geheim(type: KType) = type.classifier == GeheimVerwijzing::class

    /** Twee verschillende invullingen van de verplichte velden; een standaard die verschilt hangt ervan af. */
    private enum class Variant { EERSTE, TWEEDE }

    private fun bouw(
        constructor: KFunction<Any>,
        variant: Variant,
    ): Any? =
        try {
            val verplicht = constructor.parameters.filter { !it.isOptional }
            constructor.callBy(verplicht.associateWith { dummy(it.type, variant).also { d -> if (d === Onbekend) return null } })
        } catch (_: Exception) {
            null
        }

    /** Een waarde voor een verplicht veld van [type], [Onbekend] als er geen te maken is; `null` is een echte waarde voor een nullable type. */
    @Suppress("CyclomaticComplexMethod")
    private fun dummy(
        type: KType,
        variant: Variant,
    ): Any? {
        val eerste = variant == Variant.EERSTE
        val klasse = type.classifier as? KClass<*> ?: return Onbekend
        return when {
            type.isMarkedNullable && eerste -> {
                null
            }

            klasse == String::class -> {
                if (eerste) "a" else "bbb"
            }

            klasse == Boolean::class -> {
                !eerste
            }

            klasse == Int::class -> {
                if (eerste) 1 else -7
            }

            klasse == Long::class -> {
                if (eerste) 1L else -7L
            }

            klasse == Duration::class -> {
                if (eerste) Duration.ofSeconds(1) else Duration.ofSeconds(7)
            }

            klasse == Oin::class -> {
                Oin(if (eerste) "0".repeat(OIN_LENGTE) else "1".repeat(OIN_LENGTE))
            }

            klasse == GeheimVerwijzing::class -> {
                GeheimVerwijzing(if (eerste) "geheim-a" else "geheim-b")
            }

            klasse == Any::class -> {
                if (eerste) "a" else "bbb"
            }

            klasse.java.isEnum -> {
                klasse.java.enumConstants.let { if (eerste) it.first() else it.last() }
            }

            klasse == List::class || klasse == Set::class -> {
                verzameling(klasse, type, variant)
            }

            klasse == Map::class -> {
                if (eerste) {
                    emptyMap<String, Any?>()
                } else {
                    mapOf("bbb" to dummy(type.arguments[1].type ?: return Onbekend, variant).also { if (it === Onbekend) return Onbekend })
                }
            }

            klasse.primaryConstructor != null -> {
                bouw(checkNotNull(klasse.primaryConstructor), variant) ?: Onbekend
            }

            else -> {
                Onbekend
            }
        }
    }

    private fun verzameling(
        klasse: KClass<*>,
        type: KType,
        variant: Variant,
    ): Any? {
        val element = if (variant == Variant.EERSTE) null else dummy(type.arguments.single().type ?: return Onbekend, variant)
        if (element === Onbekend) return Onbekend
        val elementen = if (variant == Variant.EERSTE) emptyList() else listOf(element)
        return if (klasse == Set::class) elementen.toSet() else elementen
    }

    private object Onbekend

    /** De waarde zoals ze in het tenantbestand staat, of `null` als ze niet betrouwbaar als JSON-waarde te geven is (een object, `null`, een geheim). */
    private fun json(waarde: Any?): Any? =
        when (waarde) {
            is String, is Boolean, is Int, is Long -> waarde
            is Duration -> waarde.toString()
            is Enum<*> -> (waarde as? TenantbestandWaarde)?.waarde ?: waarde.name
            is Collection<*> -> waarde.map { json(it) ?: return null }
            is Map<*, *> -> waarde.entries.associate { (it.key as? String ?: return null) to (json(it.value) ?: return null) }
            else -> null
        }

    private const val OIN_LENGTE = 20
}