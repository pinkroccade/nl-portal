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
package nl.nlportal.commonground.authentication.bff

import io.github.oshai.kotlinlogging.KotlinLogging
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermission.GROUP_EXECUTE
import java.nio.file.attribute.PosixFilePermission.GROUP_READ
import java.nio.file.attribute.PosixFilePermission.GROUP_WRITE
import java.nio.file.attribute.PosixFilePermission.OTHERS_EXECUTE
import java.nio.file.attribute.PosixFilePermission.OTHERS_READ
import java.nio.file.attribute.PosixFilePermission.OTHERS_WRITE

/** De rechten en de numerieke eigenaar en groep van een sleutelbestand. */
data class SleutelBestand(
    val rechten: Set<PosixFilePermission>,
    val eigenaarUid: Long,
    val groepGid: Long,
)

/** De numerieke identiteit van het proces: zijn uid en alle groepen (primair en aanvullend, zoals de `fsGroup` van een pod). */
data class ProcesIdentiteit(
    val uid: Long,
    val gids: Set<Long>,
) {
    companion object {
        private const val PROC_SELF = "/proc/self"

        /**
         * De identiteit van dit proces, numeriek: `user.name` is `?` bij een willekeurige UID (OpenShift, `runAsUser` zonder passwd-regel),
         * dus naam-vergelijking werkt niet. Op Linux komen uid, gid en aanvullende groepen uit `/proc/self`; elders (macOS) uit een
         * tijdelijk bestand en zonder aanvullende groepen. Null als het bestandssysteem geen `unix:`-attributen kent (Windows).
         */
        fun huidig(): ProcesIdentiteit? =
            runCatching {
                val self = Path.of(PROC_SELF)
                if (Files.exists(self)) {
                    val uid = (Files.getAttribute(self, "unix:uid") as Number).toLong()
                    val gid = (Files.getAttribute(self, "unix:gid") as Number).toLong()
                    ProcesIdentiteit(uid, setOf(gid) + aanvullendeGroepen(self))
                } else {
                    val bestand = Files.createTempFile("nlp-identiteit", null)
                    try {
                        val uid = (Files.getAttribute(bestand, "unix:uid") as Number).toLong()
                        val gid = (Files.getAttribute(bestand, "unix:gid") as Number).toLong()
                        ProcesIdentiteit(uid, setOf(gid))
                    } finally {
                        Files.deleteIfExists(bestand)
                    }
                }
            }.getOrNull()

        private fun aanvullendeGroepen(self: Path): Set<Long> =
            runCatching {
                Files
                    .readAllLines(self.resolve("status"))
                    .firstOrNull { it.startsWith("Groups:") }
                    ?.removePrefix("Groups:")
                    ?.trim()
                    ?.split(Regex("\\s+"))
                    ?.mapNotNull { it.toLongOrNull() }
                    ?.toSet()
            }.getOrNull().orEmpty()
    }
}

/**
 * De bestandsrechten van een privé clientsleutel (#551, ASVS 13.3.1). Toegestaan zijn 0600 en 0400 (eigenaar) en 0440
 * (eigenaar en groep leest): dat laatste is wat een secret-mount in Kubernetes geeft (`tenancy.keysDefaultMode`, standaard 0440, eigenaar
 * root, groep de `fsGroup` van de pod, waar het proces lid van is). Voor de groep geldt: alleen lezen, en alleen als het proces zelf
 * in die groep zit. Wereld-rechten, groep-schrijf en groep-uitvoer weigeren altijd. De eigenaar is het proces of root. Alles wordt
 * numeriek vergeleken (uid en gid), nooit op naam. Een te ruim bestand weigert het opstarten buiten ontwikkeling; in ontwikkeling is
 * het een waarschuwing, want een bind-mount vanaf een ontwikkelmachine kent de rechten van de host niet. Op een bestandssysteem zonder
 * POSIX-rechten (Windows) is er niets te toetsen: de controle slaat over en zegt dat in de log. Meldingen noemen nooit een pad of
 * sleuteldeel.
 */
object SleutelRechten {
    private val logger = KotlinLogging.logger {}

    private val WERELD: Set<PosixFilePermission> = setOf(OTHERS_READ, OTHERS_WRITE, OTHERS_EXECUTE)
    private val GROEP_MUTEREN: Set<PosixFilePermission> = setOf(GROUP_WRITE, GROUP_EXECUTE)
    private const val ROOT = 0L

    /** Het bezwaar tegen [bestand] bij het proces [proces], of null als het goed is. */
    fun bezwaar(
        bestand: SleutelBestand,
        proces: ProcesIdentiteit,
    ): String? {
        val rechten = bestand.rechten
        return when {
            rechten.any { it in WERELD } -> {
                "het bestand is leesbaar of schrijfbaar voor iedereen; toegestaan is 0600, 0400 of 0440"
            }

            rechten.any { it in GROEP_MUTEREN } -> {
                "de groep mag het bestand schrijven of uitvoeren; toegestaan is 0600, 0400 of 0440"
            }

            bestand.eigenaarUid != proces.uid && bestand.eigenaarUid != ROOT -> {
                "de eigenaar is niet het proces en niet root"
            }

            GROUP_READ in rechten && bestand.groepGid !in proces.gids -> {
                "de groep van het bestand is geen groep van het proces"
            }

            // Het proces leest als eigenaar, via de groep (0440 met een groep van het proces) of als root.
            bestand.eigenaarUid != proces.uid && proces.uid != ROOT && GROUP_READ !in rechten -> {
                "het bestand is van root en niet leesbaar voor de groep; het proces kan het niet lezen (gebruik 0440 met de fsGroup van de pod)"
            }

            else -> {
                null
            }
        }
    }

    /** Toetst het sleutelbestand op [pad] van tenant [oin]; [weiger] is waar buiten ontwikkeling. */
    fun controleer(
        pad: Path,
        oin: String,
        weiger: Boolean,
    ) {
        val bestand = lees(pad)
        val proces = ProcesIdentiteit.huidig()
        if (bestand == null || proces == null) {
            logger.info { "Tenant $oin: de rechten van de clientsleutel zijn niet te toetsen op dit bestandssysteem (geen POSIX); controle overgeslagen" }
            return
        }
        beoordeel(oin, bezwaar(bestand, proces), weiger)
    }

    /** Weigert (of waarschuwt, in ontwikkeling) als [bezwaar] niet null is. */
    internal fun beoordeel(
        oin: String,
        bezwaar: String?,
        weiger: Boolean,
    ) {
        if (bezwaar == null) return
        check(!weiger) { "Tenant $oin: de clientsleutel is niet veilig opgeslagen: $bezwaar" }
        logger.warn { "Tenant $oin: de clientsleutel is niet veilig opgeslagen ($bezwaar); buiten ontwikkeling weigert de runtime het opstarten" }
    }

    private fun lees(pad: Path): SleutelBestand? {
        if (!Files.getFileStore(pad).supportsFileAttributeView("posix")) return null
        return runCatching {
            SleutelBestand(
                Files.getPosixFilePermissions(pad),
                (Files.getAttribute(pad, "unix:uid") as Number).toLong(),
                (Files.getAttribute(pad, "unix:gid") as Number).toLong(),
            )
        }.getOrNull()
    }
}