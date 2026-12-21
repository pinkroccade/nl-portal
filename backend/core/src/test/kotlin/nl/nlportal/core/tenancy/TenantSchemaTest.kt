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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

/** Seam: het JSON-schema is wat de Kotlin-typen beschrijven (het gecommitte schema met alle modules staat in :app). */
class TenantSchemaTest {
    private val schema: JsonNode = JsonMapper.builder().build().readTree(TenantSchemaGenerator.generate(TenantModules.GEEN))

    @Test
    fun `het schema is gesloten en noemt de verplichte eigenschappen`() {
        assertThat(schema["additionalProperties"].asBoolean(true)).isFalse
        assertThat(schema["required"].strings()).containsExactly("oin", "naam", "omgevingstype", "domeinen", "thema", "inlogmiddelen", "authenticatie")
        assertThat(schema["properties"]["thema"]["additionalProperties"].asBoolean(true)).isFalse
        assertThat(schema["properties"]["thema"]["required"].strings()).containsExactly("titel")
        assertThat(schema["properties"]["authenticatie"]["required"].strings()).containsExactly("issuer", "sleutelBestand")
    }

    @Test
    fun `de OIN is een tekst van twintig cijfers, zodat een ongequote OIN niet voldoet`() {
        assertThat(schema["properties"]["oin"]["type"].asString()).isEqualTo("string")
        assertThat(schema["properties"]["oin"]["pattern"].asString()).isEqualTo("^[0-9]{20}$")
    }

    @Test
    fun `opsommingen volgen de enums en domeinen en inlogmiddelen mogen niet leeg zijn`() {
        assertThat(schema["properties"]["omgevingstype"]["enum"].strings()).containsExactly("productie", "acceptatie", "test", "ontwikkeling")
        assertThat(schema["properties"]["inlogmiddelen"]["items"]["enum"].strings()).contains("digid", "digid-machtigen", "yivi", "gebruikersnaam")
        assertThat(schema["properties"]["minimumNiveau"]["enum"].strings()).containsExactly("basis", "midden", "substantieel", "hoog")
        assertThat(schema["properties"]["domeinen"]["minItems"].asInt()).isEqualTo(1)
        assertThat(schema["properties"]["domeinen"]["items"]["pattern"].asString()).isEqualTo(TenantSchemaModel.HOSTNAAM_PATROON)
        assertThat(schema["properties"]["inlogmiddelen"]["minItems"].asInt()).isEqualTo(1)
        assertThat(schema["properties"]["sessie"]["properties"]["inactiviteit"]["type"].asString()).isEqualTo("string")
    }

    @Test
    fun `de footerlinks zijn https-links en het telefoonnummer is een tel-link`() {
        val footer = schema["properties"]["thema"]["properties"]["footer"]

        assertThat(footer["additionalProperties"].asBoolean(true)).isFalse
        assertThat(footer["properties"].propertyNames().toList())
            .containsExactly("privacy", "voorwaarden", "proclaimer", "toegankelijkheid", "cookies", "vacatures", "pers", "telefoon", "contactformulier")
        assertThat(footer["properties"]["privacy"]["pattern"].asString()).isEqualTo("^https://\\S+$")
        assertThat(footer["properties"]["telefoon"]["pattern"].asString()).isEqualTo("^tel:\\S+$")
    }

    @Test
    fun `een omschrijving uit de referentie komt als description op de eigenschap, ook in een geneste klasse`() {
        val metOmschrijving =
            JsonMapper.builder().build().readTree(
                TenantSchemaGenerator.generate(
                    TenantModules.GEEN,
                    mapOf("naam" to "De naam van de gemeente.", "thema.footer.privacy" to "De privacyverklaring.", "sessie.inactiviteit" to "Duur zonder activiteit."),
                ),
            )

        assertThat(metOmschrijving["properties"]["naam"]["description"].asString()).isEqualTo("De naam van de gemeente.")
        assertThat(metOmschrijving["properties"]["thema"]["properties"]["footer"]["properties"]["privacy"]["description"].asString())
            .isEqualTo("De privacyverklaring.")
        assertThat(metOmschrijving["properties"]["sessie"]["properties"]["inactiviteit"]["description"].asString())
            .startsWith("Duur zonder activiteit.")
            .contains("ISO-8601")
        assertThat(metOmschrijving["properties"]["oin"].has("description")).isFalse
    }

    @Test
    fun `een element van een lijst of map zoekt zijn omschrijving onder een sterretje in het pad`() {
        val metOmschrijving =
            JsonMapper.builder().build().readTree(TenantSchemaGenerator.generate(TenantModules.GEEN, mapOf("koppelingen.*.url" to "Het adres van de bron.")))

        val url = metOmschrijving["properties"]["koppelingen"]["additionalProperties"]["properties"]["url"]
        assertThat(url["description"].asString()).isEqualTo("Het adres van de bron.")
    }

    @Test
    fun `een standaardwaarde uit de referentie komt als default op de eigenschap, ook bij een duur, een lijst en een map`() {
        val metStandaard =
            JsonMapper.builder().build().readTree(
                TenantSchemaGenerator.generate(
                    TenantModules.GEEN,
                    standaarden =
                        mapOf(
                            "sessie.inactiviteit" to "PT15M",
                            "minimumNiveau" to "substantieel",
                            "koppelingen" to emptyMap<String, Any>(),
                            "domeinen" to listOf("a"),
                        ),
                ),
            )

        assertThat(metStandaard["properties"]["sessie"]["properties"]["inactiviteit"]["default"].asString()).isEqualTo("PT15M")
        assertThat(metStandaard["properties"]["minimumNiveau"]["default"].asString()).isEqualTo("substantieel")
        assertThat(metStandaard["properties"]["koppelingen"]["default"].size()).isEqualTo(0)
        assertThat(metStandaard["properties"]["domeinen"]["default"].strings()).containsExactly("a")
        assertThat(metStandaard["properties"]["naam"].has("default")).isFalse
    }
}

private fun JsonNode.strings(): List<String> = (0 until size()).map { get(it).asString() }