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
package nl.nlportal.core.testing

import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.core.modulegate.ModuleGate
import nl.nlportal.core.tenancy.Oin
import org.awaitility.Awaitility.await
import org.springframework.test.context.DynamicPropertyRegistry
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.FileTime
import java.time.Duration

/**
 * Het flagd-bestand van de tests van een module op de gate. OpenFeature is een JVM-brede singleton: laat alle testcontexts van een module
 * hetzelfde bestand gebruiken (één [ModuleFlagBestand] in de `companion object`) in plaats van elk een eigen bestand. Alle flags staan standaard
 * aan voor elke tenant; `zet` schakelt er één uit of weer aan, voor alle tenants of alleen voor [alleenVoor].
 */
class ModuleFlagBestand(
    private val modules: List<ModuleFlag>,
) {
    private val bestand: Path = Files.createTempFile("module-flags", ".flagd.json")
    private val staat = modules.associateWith<ModuleFlag, Set<Oin>?> { null }.toMutableMap()

    init {
        schrijf()
    }

    /** Zet het bestand en een korte pollinterval als property van de testcontext (in een `@DynamicPropertySource`). */
    fun registreer(registry: DynamicPropertyRegistry) {
        registry.add("nl-portal.feature-flags.file") { bestand.toString() }
        registry.add("nl-portal.feature-flags.poll-interval-ms") { 200 }
    }

    /**
     * Zet de flag van [module]: aan voor [alleenVoor] (en uit voor de rest) als dat is gegeven, anders voor elke tenant aan of uit
     * ([aan]). Wacht tot de draaiende gate de wijziging ziet voor [wacht], standaard de eerste tenant.
     */
    fun zet(
        module: ModuleFlag,
        aan: Boolean,
        gate: ModuleGate,
        alleenVoor: Set<Oin>? = null,
        wacht: Oin = TestTenants.BOSRAND,
    ) {
        require(alleenVoor == null || aan) { "alleenVoor betekent aan voor die tenants; aan = false met alleenVoor is dubbelzinnig" }
        staat[module] = alleenVoor ?: if (aan) null else emptySet()
        schrijf()
        val verwacht = alleenVoor?.contains(wacht) ?: aan
        // Ruim bemeten: de flag-poll (200 ms) haalt op een volgelopen CI-runner soms de 10 s niet.
        await().atMost(Duration.ofSeconds(30)).until { gate.beoordeel(module, wacht).flag == verwacht }
    }

    /** Zet elke flag weer aan voor elke tenant. */
    fun herstel(gate: ModuleGate) = modules.forEach { zet(it, true, gate) }

    private fun schrijf() {
        val flags =
            modules.joinToString(", ") { module ->
                val voor = staat[module]
                val oins = voor?.joinToString { oin -> "\"${oin.value}\"" }
                val targeting = if (voor == null) "" else """, "targeting": { "if": [{ "in": [{ "var": "tenant" }, [$oins]] }, "on", "off"] }"""
                val standaard = if (voor == null) "on" else "off"
                """"${module.flag.key}": { "state": "ENABLED", "variants": { "on": true, "off": false }, "defaultVariant": "$standaard"$targeting }"""
            }
        val inhoud = """{ "${'$'}schema": "https://flagd.dev/schema/v0/flags.json", "flags": { $flags } }"""
        // De flagd-bestandsbron pollt op de wijzigingstijd van het bestand. Een gewone schrijfactie (afkappen, dan schrijven) kan midden in een poll
        // een halfleeg bestand opleveren, en twee schrijfacties binnen de resolutie van het bestandssysteem krijgen dezelfde tijd, waarna de
        // eindstand nooit meer wordt opgepikt (#562). Schrijf daarom naast het bestand, geef het een strikt latere tijd en verplaats het atomair.
        val tijdelijk = bestand.resolveSibling("${bestand.fileName}.tmp")
        Files.writeString(tijdelijk, inhoud)
        val vorige = Files.getLastModifiedTime(bestand).toMillis()
        Files.setLastModifiedTime(tijdelijk, FileTime.fromMillis(maxOf(System.currentTimeMillis(), vorige + 1000)))
        // Vermoedelijk weigert Windows de vervanging zolang de flagd-poller het bestand open heeft (AccessDeniedException of sharing violation, #776); niet bewezen.
        metHerhalingBijBezetBestand {
            Files.move(tijdelijk, bestand, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }
    }
}

private const val STANDAARD_MAX_POGINGEN = 100
private const val PAUZE_TUSSEN_POGINGEN_MS = 50L

/**
 * Voert [actie] uit en herhaalt hem na [pauze] als het bestand bezet is (toegang geweigerd of sharing violation), tot [maxPogingen] pogingen. Een andere fout (ook een ontbrekend bestand) gaat
 * ongewijzigd door; bij de laatste weigering gaat die door met het aantal pogingen in het bericht.
 */
fun metHerhalingBijBezetBestand(
    maxPogingen: Int = STANDAARD_MAX_POGINGEN,
    pauze: () -> Unit = { Thread.sleep(PAUZE_TUSSEN_POGINGEN_MS) },
    actie: () -> Unit,
) {
    for (poging in 1..maxPogingen) {
        try {
            return actie()
        } catch (e: FileSystemException) {
            if (e is NoSuchFileException || e is AtomicMoveNotSupportedException) throw e
            if (poging == maxPogingen) {
                throw FileSystemException(e.file, e.otherFile, "${e.reason} (na $maxPogingen pogingen)").apply { initCause(e) }
            }
            pauze()
        }
    }
}