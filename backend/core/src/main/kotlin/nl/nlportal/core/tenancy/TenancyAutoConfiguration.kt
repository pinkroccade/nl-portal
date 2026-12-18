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

import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.beans.factory.InitializingBean
import org.springframework.beans.factory.ObjectProvider
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Condition
import org.springframework.context.annotation.ConditionContext
import org.springframework.context.annotation.Conditional
import org.springframework.core.env.Environment
import org.springframework.web.server.adapter.ForwardedHeaderTransformer
import org.springframework.core.type.AnnotatedTypeMetadata
import java.nio.file.Path

private val logger = KotlinLogging.logger {}

private fun Environment.pad(eigenschap: String): Path? = getProperty(eigenschap)?.takeIf { it.isNotBlank() }?.let { Path.of(it) }

/**
 * Een tenant die met `thema.logo` of `thema.favicon` naar een asset verwijst, werkt alleen met een assetmap (`nl-portal.assetmap`): zonder die map
 * zou elk assetverzoek stil een 404 geven. De start weigert dan, met de OIN van de tenant.
 */
internal fun controleerAssetmapAanwezig(
    tenants: List<TenantDefinition>,
    assetmap: Path?,
) {
    if (assetmap != null) return
    val zonder = tenants.filter { TenantAsset.naamUit(it.thema.logo) != null || TenantAsset.naamUit(it.thema.favicon) != null }.map { it.oin.value }
    check(zonder.isEmpty()) { "nl-portal.assetmap is niet ingesteld, maar thema.logo of thema.favicon verwijst naar een tenant-asset (tenant: ${zonder.joinToString()})" }
}

/** De vaste basismap van de clientsleutels; per tenant een map met de OIN als naam (zie [ClientSleutelBestand]). */
const val SLEUTELMAP = "nl-portal.sleutelmap"

/** Waar of de tenancy aanstaat: de eigenschap bestaat, met welke waarde dan ook (anders zou `false` haar stil uitzetten). */
internal class TenancyIngesteld : Condition {
    override fun matches(
        context: ConditionContext,
        metadata: AnnotatedTypeMetadata,
    ) = context.environment.containsProperty("nl-portal.tenancy.directory")
}

/**
 * Laadt en valideert de tenantbestanden bij opstarten (een fout weigert het opstarten), en zet de tenantresolutie
 * vóór de security-keten. Staat aan zodra `nl-portal.tenancy.directory` een waarde heeft, welke dan ook: `false` of een lege waarde zet de tenancy niet uit maar weigert het opstarten.
 */
@AutoConfiguration
@Conditional(TenancyIngesteld::class)
@EnableConfigurationProperties(TenancyProperties::class)
class TenancyAutoConfiguration {
    /** De bijdragen van de modules op het klassenpad (`ServiceLoader`); een eigen bean vervangt ze, bijvoorbeeld in een test. */
    @Bean
    @ConditionalOnMissingBean(TenantModules::class)
    fun tenantModules(): TenantModules = TenantModules.ontdek()

    @Bean
    fun tenantDirectory(
        properties: TenancyProperties,
        modules: TenantModules,
        environment: Environment,
    ): TenantDirectory {
        val directory = requireNotNull(properties.directory?.takeIf { it.isNotBlank() }) { "nl-portal.tenancy.directory is leeg; noem de map met de tenantbestanden" }
        val tenants = TenantFileLoader(modules = modules, sleutelmap = environment.pad(SLEUTELMAP), assetmap = environment.pad(TenantAsset.ASSETMAP)).load(Path.of(directory)).orThrow()
        controleerAssetmapAanwezig(tenants, environment.pad(TenantAsset.ASSETMAP))
        logger.info { "Tenants geladen: ${tenants.joinToString { "${it.oin} (${it.domeinen.joinToString()})" }}" }
        return TenantDirectory(tenants)
    }

    @Bean
    @ConditionalOnMissingBean(GeheimenBron::class)
    fun geheimenBron(environment: Environment): GeheimenBron = OmgevingGeheimenBron(environment)

    @Bean
    fun tenantWebFilter(
        directory: TenantDirectory,
        properties: TenancyProperties,
    ) = TenantWebFilter(directory, TrustedProxies(properties.trustedProxies))

    /** Een niet-gemigreerde module (besluiten, openklant, openproduct) kan niet aan staan in een runtime met meer dan één tenant. */
    @Bean
    fun managementExposureGuard(environment: Environment) = ManagementExposureGuard(environment)

    @Bean
    fun forwardedHeadersGuard(
        environment: Environment,
        transformer: ObjectProvider<ForwardedHeaderTransformer>,
    ) = ForwardedHeadersGuard(environment) { transformer.getIfAvailable() != null }

    /** Weigert het opstarten zonder TLS naar Redis als een tenant `productie` of `acceptatie` is (#799). */
    @Bean
    fun redisTlsGuard(
        environment: Environment,
        directory: TenantDirectory,
    ) = RedisTlsGuard(environment) { directory.tenants.map { it.omgevingstype } }

    @Bean
    fun tenantObservationConvention() = TenantServerRequestObservationConvention()

    /** De bean bestaat voor het bijeffect: het registreren van de MDC-brug en de globale Reactor-hook voor context-propagatie. */
    @Bean
    fun registreerOinMdcBrug() = OinMdcBridge
}