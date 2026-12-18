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
package nl.nlportal.zakenapi.service

import com.github.benmanes.caffeine.cache.Ticker
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import nl.nlportal.catalogiapi.domain.ZaakType
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.core.testing.TestTenants.WIJDE_VELD
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** De catalogi-cache: sleutel met tenant en bron (ZB-C1), begrensd en met TTL (ZB-C3), geen foutcaching (ZB-C4) en single-flight per request. */
class CatalogusCacheTest {
    private val tijd = AtomicLong(0)
    private val ticker = Ticker { tijd.get() }
    private val ttl = Duration.ofMinutes(10)
    private val url = "https://catalogi.example/catalogi/api/v1/zaaktypen/1"

    private fun zaaktype(omschrijving: String) = ZaakType(identificatie = "ZT", omschrijving = omschrijving)

    @Test
    fun `een tweede aanvraag voor dezelfde url komt uit de cache`() =
        runTest {
            val cache = CatalogusCache(ticker = ticker)
            val aanroepen = AtomicInteger()

            TestTenants.alsTenant(BOSRAND) {
                repeat(3) {
                    cache.zaaktype("hoofd", url, ttl) {
                        aanroepen.incrementAndGet()
                        zaaktype("a")
                    }
                }
            }

            assertThat(aanroepen.get()).isEqualTo(1)
        }

    @Test
    fun `gelijktijdige aanvragen voor dezelfde url kosten een aanroep`() =
        runTest {
            val cache = CatalogusCache(ticker = ticker)
            val aanroepen = AtomicInteger()

            TestTenants.alsTenant(BOSRAND) {
                coroutineScope {
                    (1..20)
                        .map {
                            async {
                                cache.zaaktype("hoofd", url, ttl) {
                                    aanroepen.incrementAndGet()
                                    zaaktype("a")
                                }
                            }
                        }.awaitAll()
                }
            }

            assertThat(aanroepen.get()).isEqualTo(1)
        }

    @Test
    fun `twee tenants met dezelfde url krijgen elk hun eigen antwoord`() =
        runTest {
            val cache = CatalogusCache(ticker = ticker)

            val a = TestTenants.alsTenant(BOSRAND) { cache.zaaktype("hoofd", url, ttl) { zaaktype("van bosrand") } }
            val b = TestTenants.alsTenant(WIJDE_VELD) { cache.zaaktype("hoofd", url, ttl) { zaaktype("van wijde veld") } }

            assertThat(a.omschrijving).isEqualTo("van bosrand")
            assertThat(b.omschrijving).isEqualTo("van wijde veld")
        }

    @Test
    fun `dezelfde url in twee bronnen geeft twee entries`() =
        runTest {
            val cache = CatalogusCache(ticker = ticker)

            val hoofd = TestTenants.alsTenant(BOSRAND) { cache.zaaktype("hoofd", url, ttl) { zaaktype("hoofd") } }
            val lees = TestTenants.alsTenant(BOSRAND) { cache.zaaktype("lees", url, ttl) { zaaktype("lees") } }

            assertThat(hoofd.omschrijving).isEqualTo("hoofd")
            assertThat(lees.omschrijving).isEqualTo("lees")
        }

    @Test
    fun `na de ttl volgt een nieuwe aanvraag`() =
        runTest {
            val cache = CatalogusCache(ticker = ticker)
            val aanroepen = AtomicInteger()

            TestTenants.alsTenant(BOSRAND) {
                cache.zaaktype("hoofd", url, ttl) {
                    aanroepen.incrementAndGet()
                    zaaktype("a")
                }
                tijd.addAndGet(ttl.minusSeconds(1).toNanos())
                cache.zaaktype("hoofd", url, ttl) {
                    aanroepen.incrementAndGet()
                    zaaktype("a")
                }
                tijd.addAndGet(Duration.ofSeconds(2).toNanos())
                cache.zaaktype("hoofd", url, ttl) {
                    aanroepen.incrementAndGet()
                    zaaktype("a")
                }
            }

            assertThat(aanroepen.get()).isEqualTo(2)
        }

    @Test
    fun `een fout komt niet in de cache`() =
        runTest {
            val cache = CatalogusCache(ticker = ticker)
            val aanroepen = AtomicInteger()

            val tweede =
                TestTenants.alsTenant(BOSRAND) {
                    assertThrows<IllegalStateException> {
                        cache.zaaktype("hoofd", url, ttl) {
                            aanroepen.incrementAndGet()
                            error("bron stuk")
                        }
                    }
                    cache.zaaktype("hoofd", url, ttl) {
                        aanroepen.incrementAndGet()
                        zaaktype("herstel")
                    }
                }

            assertThat(tweede.omschrijving).isEqualTo("herstel")
            assertThat(aanroepen.get()).isEqualTo(2)
        }

    @Test
    fun `een lege lijst statustypen komt niet in de cache`() =
        runTest {
            val cache = CatalogusCache(ticker = ticker)
            val aanroepen = AtomicInteger()

            TestTenants.alsTenant(BOSRAND) {
                repeat(2) {
                    cache.statustypen("hoofd", url, ttl) {
                        aanroepen.incrementAndGet()
                        emptyList()
                    }
                }
            }

            assertThat(aanroepen.get()).isEqualTo(2)
        }

    @Test
    fun `de cache is begrensd`() =
        runTest {
            val cache = CatalogusCache(maximumSize = 2, ticker = ticker)

            TestTenants.alsTenant(BOSRAND) {
                (1..10).forEach { n -> cache.zaaktype("hoofd", "$url/$n", ttl) { zaaktype("$n") } }
            }
            cache.opruimen()

            assertThat(cache.omvang()).isLessThanOrEqualTo(2)
        }

    @Test
    fun `zonder tenant weigert de cache`() =
        runTest {
            val cache = CatalogusCache(ticker = ticker)

            assertThrows<nl.nlportal.core.tenancy.TenantContextMissingException> { cache.zaaktype("hoofd", url, ttl) { zaaktype("a") } }
        }
}