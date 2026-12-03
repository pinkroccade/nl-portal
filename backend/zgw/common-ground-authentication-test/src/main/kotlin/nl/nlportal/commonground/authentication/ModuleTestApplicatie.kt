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
package nl.nlportal.commonground.authentication

import nl.nlportal.commonground.authentication.bff.BffAutoConfiguration
import nl.nlportal.core.security.OauthSecurityAutoConfiguration
import org.springframework.boot.autoconfigure.SpringBootApplication

/**
 * De `@SpringBootApplication` van een moduletest. De test levert zelf een tenant (`TestTenants`); de beveiliging van de
 * applicatie en de login (BFF, ADR 0022) hebben daar geen identity provider en geen clientsleutel. Eén plek in plaats van een
 * uitsluiting per `TestApplication`: een nieuwe module of migratie voegt er geen toe (#551). De tests van `:app` en `:app-dev`
 * draaien de echte login en gebruiken gewoon `@SpringBootApplication`.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@SpringBootApplication(exclude = [OauthSecurityAutoConfiguration::class, BffAutoConfiguration::class])
annotation class ModuleTestApplicatie