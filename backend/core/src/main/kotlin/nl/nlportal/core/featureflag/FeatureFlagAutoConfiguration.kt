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
package nl.nlportal.core.featureflag

import dev.openfeature.contrib.providers.flagd.Config
import dev.openfeature.contrib.providers.flagd.FlagdOptions
import dev.openfeature.contrib.providers.flagd.FlagdProvider
import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.OpenFeatureAPI
import java.nio.charset.CharacterCodingException
import java.nio.file.Files
import java.nio.file.Path
import tools.jackson.core.JacksonException
import tools.jackson.databind.json.JsonMapper
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.core.io.ClassPathResource

/**
 * Wires OpenFeature. The default provider is flagd in file mode, so NL Portal works without a flag server;
 * define a [FeatureProvider] bean to plug in another OpenFeature provider.
 */
@AutoConfiguration
@EnableConfigurationProperties(FeatureFlagProperties::class)
class FeatureFlagAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(FeatureProvider::class)
    fun featureProvider(properties: FeatureFlagProperties): FeatureProvider {
        val flagBestand = properties.file ?: bundledFlagFile()
        controleerVervallenFlags(flagBestand)
        return FlagdProvider(flagdOpties(properties, flagBestand))
    }

    @Bean
    @ConditionalOnMissingBean(OpenFeatureAPI::class)
    fun openFeatureApi(featureProvider: FeatureProvider): OpenFeatureAPI = OpenFeatureAPI.getInstance().also { it.setProviderAndWait(featureProvider) }

    @Bean
    @ConditionalOnMissingBean(FeatureGate::class)
    fun featureGate(openFeatureApi: OpenFeatureAPI): FeatureGate = OpenFeatureFeatureGate(openFeatureApi.client)

    @Bean
    @ConditionalOnMissingBean(FeatureContextFactory::class)
    fun featureContextFactory(properties: FeatureFlagProperties): FeatureContextFactory = FeatureContextFactory(properties.context)

    companion object {
        /** De vrije objectflag `ops.frontend.custom-toggles` is vervallen (#713); een flagbestand dat hem nog bevat weigert het opstarten. */
        internal const val VERVALLEN_FLAG = "ops.frontend.custom-toggles"

        private val FLAGBESTAND_MAPPER = JsonMapper.builder().build()

        /** Draait alleen bij het opstarten: een flag die later via hot-reload (flagd pollt) wordt toegevoegd wordt hier niet meer gezien. */
        internal fun controleerVervallenFlags(flagBestand: String) {
            val pad = Path.of(flagBestand)
            if (!Files.isRegularFile(pad)) return
            val flags =
                try {
                    FLAGBESTAND_MAPPER.readTree(Files.newBufferedReader(pad, Charsets.UTF_8)).path("flags")
                } catch (e: JacksonException) {
                    throw IllegalStateException("Het flagbestand '$flagBestand' is geen geldige JSON: ${e.originalMessage}", e)
                } catch (e: CharacterCodingException) {
                    throw IllegalStateException("Het flagbestand '$flagBestand' is geen geldige JSON: het bestand is geen geldige UTF-8.", e)
                }
            check(!flags.has(VERVALLEN_FLAG)) {
                "De flag '$VERVALLEN_FLAG' in het flagbestand is vervallen: flags zijn alleen aan of uit (ADR 0020 en 0021) en de frontend leest geen vrije toggles meer. Verwijder de flag uit het flagbestand."
            }
        }

        internal fun flagdOpties(
            properties: FeatureFlagProperties,
            flagBestand: String,
        ): FlagdOptions =
            FlagdOptions
                .builder()
                .resolverType(Config.Resolver.FILE)
                .offlineFlagSourcePath(flagBestand)
                .offlinePollIntervalMs(properties.pollIntervalMs)
                .apply { properties.initTimeoutMs?.let { deadline(it) } }
                .build()

        // The flagd file provider reads a file system path, so the bundled flag file is copied out of the classpath.
        internal fun bundledFlagFile(): String {
            val file = Files.createTempFile("nl-portal-feature-flags", ".flagd.json")
            Files.write(file, ClassPathResource("feature-flags/default.flagd.json").contentAsByteArray)
            file.toFile().deleteOnExit()
            return file.toString()
        }
    }
}