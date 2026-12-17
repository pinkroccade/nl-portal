/*
 * Copyright 2015-2023 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.graphql

import graphql.scalars.ExtendedScalars
import graphql.schema.idl.RuntimeWiring
import nl.nlportal.core.modulegate.ModuleEndpoints
import nl.nlportal.core.modulegate.ModuleGate
import nl.nlportal.graphql.customtype.graphqlLocalDateTimeType
import nl.nlportal.graphql.customtype.graphqlZonedDateTimeType
import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean
import org.springframework.graphql.execution.RuntimeWiringConfigurer
import org.springframework.web.server.i18n.AcceptHeaderLocaleContextResolver
import java.util.Locale

@AutoConfiguration
class GraphqlAutoConfiguration {
    @Bean
    fun runtimeWiringConfigurer(): RuntimeWiringConfigurer =
        RuntimeWiringConfigurer { wiringBuilder: RuntimeWiring.Builder ->
            wiringBuilder
                .scalar(ExtendedScalars.GraphQLBigDecimal)
                .scalar(ExtendedScalars.GraphQLBigInteger)
                .scalar(ExtendedScalars.GraphQLLong)
                .scalar(ExtendedScalars.PositiveFloat)
                .scalar(ExtendedScalars.Json)
                .scalar(ExtendedScalars.LocalTime)
                .scalar(ExtendedScalars.DateTime)
                .scalar(ExtendedScalars.Date)
                .scalar(ExtendedScalars.Locale)
                .scalar(ExtendedScalars.UUID)
                .scalar(graphqlZonedDateTimeType)
                .scalar(graphqlLocalDateTimeType)
        }

    /** The GraphQL side of the central module gate: every root field passes the gate for the tenant of the request. */
    @Bean
    @ConditionalOnMissingBean(ModuleGateInstrumentation::class)
    fun moduleGateInstrumentation(
        endpoints: ModuleEndpoints,
        gate: ModuleGate,
    ) = ModuleGateInstrumentation(endpoints, gate)

    /**
     * Zonder `Accept-Language` valt de taalresolver van Spring Boot terug op de standaardtaal van de JVM (op een CI-runner `en`); dat
     * moet `nl` zijn. Een expliciet ingestelde standaardtaal (`spring.web.locale`) en een vaste resolver blijven ongemoeid.
     */
    @Bean
    fun standaardTaalNl(): BeanPostProcessor = StandaardTaalNl()

    @Bean
    @ConditionalOnMissingBean(GraphQLExceptionHandler::class)
    fun graphQLExceptionHandler() = GraphQLExceptionHandler()
}

internal class StandaardTaalNl : BeanPostProcessor {
    override fun postProcessAfterInitialization(
        bean: Any,
        beanName: String,
    ): Any {
        if (bean is AcceptHeaderLocaleContextResolver && bean.defaultLocale == null) bean.defaultLocale = Locale.of("nl")
        return bean
    }
}