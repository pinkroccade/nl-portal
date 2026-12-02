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

/**
 * De bestandsrechten van een privé clientsleutel (#551, ASVS 13.3.1): alleen de eigenaar mag erbij (0600 of 0400), en de eigenaar is
 * het proces zelf of root (een secret-mount van de orkestratie is van root; mount hem met `defaultMode: 0400`). Een te ruim
 * bestand weigert het opstarten buiten ontwikkeling; in ontwikkeling is het een waarschuwing, want een bind-mount vanaf een
 * ontwikkelmachine kent de rechten van de host niet. Op een bestandssysteem zonder POSIX-rechten (Windows) is er niets te
 * toetsen: de controle slaat over en zegt dat in de log. Meldingen noemen nooit een pad of sleuteldeel.
 */
object SleutelRechten {
    private val logger = KotlinLogging.logger {}

    private val TE_RUIM: Set<PosixFilePermission> = setOf(GROUP_READ, GROUP_WRITE, GROUP_EXECUTE, OTHERS_READ, OTHERS_WRITE, OTHERS_EXECUTE)

    /** Het bezwaar tegen [rechten] en [eigenaar] van een sleutelbestand bij proces-gebruiker [proces], of null als ze goed zijn. */
    fun bezwaar(
        rechten: Set<PosixFilePermission>,
        eigenaar: String,
        proces: String,
    ): String? =
        when {
            rechten.any { it in TE_RUIM } -> "de rechten zijn te ruim; alleen de eigenaar mag het bestand lezen (0600 of 0400)"
            eigenaar != proces && eigenaar != "root" -> "de eigenaar is niet het proces en niet root"
            else -> null
        }

    /** Toetst het sleutelbestand op [pad] van tenant [oin]; [weiger] is waar buiten ontwikkeling. */
    fun controleer(
        pad: Path,
        oin: String,
        weiger: Boolean,
    ) {
        val posix = Files.getFileStore(pad).supportsFileAttributeView("posix")
        if (!posix) {
            logger.info { "Tenant : de rechten van de clientsleutel zijn niet te toetsen op dit bestandssysteem (geen POSIX); controle overgeslagen" }
            return
        }
        val bezwaar = bezwaar(Files.getPosixFilePermissions(pad), Files.getOwner(pad).name, System.getProperty("user.name"))
        if (bezwaar == null) return
        check(!weiger) { "Tenant : de clientsleutel is niet veilig opgeslagen: " }
        logger.warn { "Tenant : de clientsleutel is niet veilig opgeslagen (); buiten ontwikkeling weigert de runtime het opstarten" }
    }
}