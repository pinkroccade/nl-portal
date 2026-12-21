/*
 * Copyright 2015-2024 Den Haag, Ritense, the Netherlands.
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
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.testing.Test

val testSourceSet = the<SourceSetContainer>().named("test").get()

tasks.register<Test>("integrationTest") {
    group = "verification"
    description =
        """
        Composes docker containers and runs Tests tagged with "integration".
        NB! Project root must contain a docker compose file with the following name: docker-compose-override.yml
        """.trimIndent()
    testClassesDirs = testSourceSet.output.classesDirs
    classpath = testSourceSet.runtimeClasspath
    useJUnitPlatform {
        includeTags("integration")
    }
}

tasks.withType<Test>().configureEach {
    // De flagd-provider start in elke testcontext; onder parallelle belasting is zijn standaard-deadline te krap (#562).
    systemProperty("nl-portal.feature-flags.init-timeout-ms", "30000")
    // De actieve gezondheidscontrole (#667) is een klokgestuurde achtergrondlus. In een testcontext is dat onvoorspelbaar verkeer naar
    // de mockbronnen, dat alleen onder CI-vertraging een test kan raken. Tests sturen de controle zelf aan (KoppelingRegister.controleer);
    // de lus heeft eigen tests. Eén plek voor alle modules, uit tenzij een test haar bewust aanzet.
    systemProperty("nl-portal.gezondheidscontrole.enabled", "false")
    // Een rode test moet in de CI-log zijn echte melding tonen, niet alleen de regel van de assertion.
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showCauses = true
        showStackTraces = false
    }
}

// De integratietests leunen op externe containers (docker compose) en horen niet uit de build-cache te komen (#757).
tasks.named<Test>("integrationTest") {
    outputs.cacheIf { false }
}

tasks.named<Test>("test") {
    useJUnitPlatform {
        excludeTags("integration")
    }
}

tasks.named("check") {
    dependsOn(tasks.getByName("integrationTest"))
}

apply(plugin = "jacoco")

tasks.named<JacocoReport>("jacocoTestReport") {
    dependsOn(tasks.named("test"))
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
}