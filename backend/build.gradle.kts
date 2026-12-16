/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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
import io.spring.gradle.dependencymanagement.dsl.DependencyManagementExtension
import io.spring.gradle.dependencymanagement.org.codehaus.plexus.interpolation.os.Os.FAMILY_MAC
import org.apache.tools.ant.taskdefs.condition.Os
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import java.net.URI

plugins {
    java

    // IntelliJ
    idea

    // Apply the Kotlin JVM plugin to add support for Kotlin on the JVM.
    kotlin("jvm")

    // Classes annotated with @Configuration, @Controller, @RestController, @Service or @Repository are automatically opened
    // https://kotlinlang.org/docs/reference/compiler-plugins.html#spring-support

    kotlin("plugin.spring")
    kotlin("plugin.allopen")

    // Allows to package executable jar or war archives, run Spring Boot applications,
    // and use the dependency management
    // https://docs.spring.io/spring-boot/docs/current/gradle-plugin/reference/html/
    id("org.springframework.boot")

    // A Gradle plugin that provides Maven-like dependency management and exclusions
    // https://docs.spring.io/dependency-management-plugin/docs/current/reference/html/
    id("io.spring.dependency-management")

    // For dependency version upgrades "gradle dependencyUpdates -Drevision=release"
    id("com.github.ben-manes.versions")

    // Checkstyle
    id("com.diffplug.spotless")

    // Docker-compose plugin
    id("com.avast.gradle.docker-compose")

    id("com.github.jk1.dependency-license-report")

    id("org.sonarqube")
}

// Copyright headers (ADR 0015): a file that already carries the Ritense header keeps it (year frozen), every
// other file gets the PinkRoccade header. Leading whitespace or a BOM must not hide an existing Ritense header.
val ritenseHeader = """\A[\x{FEFF}\s]*/\*\s*\n\s*\* Copyright [^\n]*Den Haag, Ritense"""
val notRitenseHeader = """\A(?![\x{FEFF}\s]*/\*\s*\n\s*\* Copyright [^\n]*Den Haag, Ritense)"""

fun copyrightHeaders(addHeaderStep: (File) -> com.diffplug.gradle.spotless.FormatExtension.LicenseHeaderConfig) {
    addHeaderStep(rootProject.file("licenses/ritense.template")).named("ritense").onlyIfContentMatches(ritenseHeader)
    addHeaderStep(rootProject.file("licenses/pinkroccade.template"))
        .named("pinkroccade")
        .onlyIfContentMatches(notRitenseHeader)
}

// The PinkRoccade end year only moves in changed files: a separate format with ratchetFrom that is only registered
// for spotlessApply. spotlessCheck (CI) accepts any year and needs no git history.
val bumpCopyrightYear = gradle.startParameter.taskNames.any { it.substringAfterLast(':') == "spotlessApply" }
val copyrightRatchetFrom = providers.gradleProperty("copyrightRatchetFrom").getOrElse("origin/main")

fun com.diffplug.gradle.spotless.SpotlessExtension.pinkroccadeCopyrightYear(
    name: String,
    delimiter: String,
    vararg targets: String,
) {
    if (!bumpCopyrightYear) return
    format(name) {
        target(*targets)
        ratchetFrom(copyrightRatchetFrom)
        licenseHeaderFile(rootProject.file("licenses/pinkroccade.template"), delimiter)
            .onlyIfContentMatches(notRitenseHeader)
            .updateYearWithLatest(true)
    }
}

spotless {
    kotlinGradle {
        target("*.gradle.kts", "gradle/*.gradle.kts")
        ktlint()
        copyrightHeaders { licenseHeaderFile(it, "\\w.*") }
    }
    pinkroccadeCopyrightYear("pinkroccadeCopyrightYearKts", "\\w.*", "*.gradle.kts", "gradle/*.gradle.kts")
}

allprojects {
    repositories {
        // Parent-POM van flagd-api (#1224): de POM van flagd-api vraagt die als bereik [1.0,2.0). Een parent loopt niet langs
        // constraints of resolutionStrategy; zonder deze repo vraagt Gradle elke build maven-metadata.xml op en valt een
        // tijdelijke Maven-fout de build. De repo bevat alleen 1.0.0 (byte-gelijk aan Central, gecontroleerd door
        // verification-metadata.xml) en is exclusief voor dit ene module.
        exclusiveContent {
            forRepository { maven(rootProject.layout.projectDirectory.dir("gradle/openfeature-parent-repo")) }
            filter { includeModule("dev.openfeature.contrib", "parent") }
        }
        // Always first ask Google's mirror of Maven Central: Central rate-limits (HTTP 429) shared runner IPs (CI and
        // Renovate's artifact update, which cannot pass an environment variable from the repository config).
        // A 404 falls through to mavenCentral(); artifact hashes are still checked by gradle/verification-metadata.xml.
        maven(URI("https://maven-central.storage-download.googleapis.com/maven2/"))
        mavenCentral()
    }
}

subprojects {
    println("Enabling com.avast.gradle.docker-compose plugin in project ${project.name}...")
    apply(plugin = "com.avast.gradle.docker-compose")

    println("Enabling com.diffplug.spotless plugin in project ${project.name}...")
    apply(plugin = "com.diffplug.spotless")

    apply(plugin = "java")

    configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        kotlin {
            ktlint()
            copyrightHeaders { licenseHeaderFile(it) }
        }
        kotlinGradle {
            target("*.gradle.kts", "gradle/*.gradle.kts")
            ktlint()
            copyrightHeaders { licenseHeaderFile(it, "\\w.*") }
        }
        pinkroccadeCopyrightYear("pinkroccadeCopyrightYearKt", "(package |@file|import )", "src/**/*.kt")
        pinkroccadeCopyrightYear("pinkroccadeCopyrightYearKts", "\\w.*", "*.gradle.kts", "gradle/*.gradle.kts")
    }

    java {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(providers.gradleProperty("javaVersion").get()))
        }
    }

    if (!(project.path.contains("gradle"))) {
        println("Enabling Spring Boot plugin in project ${project.name}...")
        apply(plugin = "org.springframework.boot")

        println("Enabling Spring Boot Dependency Management in project ${project.name}...")
        apply(plugin = "io.spring.dependency-management")

        configure<DependencyManagementExtension> {
            imports {
                mavenBom("io.netty:netty-bom:${Versions.netty}")
                mavenBom("io.grpc:grpc-bom:${Versions.grpc}")
                // Whole-BOM, not per-artifact: jackson-annotations keeps its own 2.x
                // line, so forcing only core/databind leaves annotations on Boot's
                // older pin and databind hits NoClassDefFoundError on classes added
                // in the newer annotations jar.
                mavenBom("tools.jackson:jackson-bom:${Versions.jackson}")
            }
            dependencies {
                // Security overrides on top of the Spring Boot BOM (versie: springBootVersion in gradle.properties).
                dependency("org.apache.httpcomponents.core5:httpcore5:${Versions.httpCore5}")
                dependency("org.apache.httpcomponents.core5:httpcore5-h2:${Versions.httpCore5}")
                dependency("org.bouncycastle:bcprov-jdk18on:${Versions.bouncyCastle}")
                dependency("com.google.guava:guava:${Versions.guava}")
                dependency("com.graphql-java:graphql-java:${Versions.graphqlJava}")
            }
        }
    }

    println("Enabling Kotlin Spring plugin in project ${project.name}...")
    apply(plugin = "org.jetbrains.kotlin.plugin.spring")

    println("Enabling Kotlin All-open plugin in project ${project.name}...")
    apply(plugin = "org.jetbrains.kotlin.plugin.allopen")

    tasks.withType<KotlinJvmCompile>().configureEach {
        compilerOptions {
            allWarningsAsErrors.set(true)
            freeCompilerArgs.add("-Xjsr305=strict")
            freeCompilerArgs.add("-Xemit-jvm-type-annotations")
        }
    }

    apply(from = "${rootProject.projectDir}/gradle/testing.gradle.kts")

    sonar {
        properties {
            property(
                "sonar.coverage.jacoco.xmlReportPaths",
                "${layout.buildDirectory.get()}/reports/jacoco/test/jacocoTestReport.xml",
            )
        }
    }

    if (Os.isFamily(FAMILY_MAC)) {
        println("Configure docker compose for macOs")
        dockerCompose {
            executable = "/usr/local/bin/docker-compose"
            dockerExecutable = "/usr/local/bin/docker"
        }
    }
}

sonar {
    properties {
        property("sonar.projectKey", "pinkroccade_nl-portal-backend")
        property("sonar.projectName", "nl-portal-backend")
        property("sonar.organization", "pinkroccade")
        property("sonar.token", System.getenv("SONAR_TOKEN"))
    }
}

listOf(":app", ":gradle:license-report", ":architecture-test").forEach { modulePath ->
    project(modulePath) {
        sonar {
            isSkipProject = true
        }
    }
}

// Eén rapporttaak per project (#790): een taak op het root-project die de configuraties van andere projecten oplost,
// doet dat zonder het exclusieve lock van die projecten en faalt met org.gradle.parallel=true. Zo lost elk project
// alleen zijn eigen configuraties op; `./gradlew htmlDependencyReport` selecteert de taak in alle projecten.
allprojects {
    val rapportSubmap = if (path == ":") "root" else path.removePrefix(":").replace(":", "-")
    tasks.register<HtmlDependencyReportTask>("htmlDependencyReport") {
        projects = setOf(project)
        reports.html.outputLocation = rootProject.layout.buildDirectory.dir("reports/project/dependencies/$rapportSubmap")
    }
}

// Vangnet (#1224): faalt als de opgeloste graaf van compile-, runtime- en testRuntimeClasspath een dynamische versie
// (bereik, +, latest.*) bevat die niet door een strikte constraint op een vaste versie is vastgezet. Een bereik wordt elke
// build opnieuw opgelost en laat de build falen bij een tijdelijke Maven-fout. Per project een eigen taak, om dezelfde
// reden als htmlDependencyReport hierboven. Draai met `mise run backend:versiebereiken-check`.
allprojects {
    tasks.register("controleerVersiebereiken") {
        group = "verification"
        description = "Faalt bij een niet-vastgezet dynamisch versiebereik in de opgeloste graaf"
        doLast {
            fun dynamisch(v: String) = v.isNotBlank() && (v.any { it in "[]()" } || v.endsWith("+") || v.startsWith("latest."))
            val schendingen = sortedSetOf<String>()
            listOf("compileClasspath", "runtimeClasspath", "testRuntimeClasspath").forEach { naam ->
                val configuratie = configurations.findByName(naam)?.takeIf { it.isCanBeResolved } ?: return@forEach
                val edges =
                    configuratie.incoming.resolutionResult.allDependencies
                        .filterIsInstance<ResolvedDependencyResult>()
                val vastgezet =
                    edges
                        .mapNotNull { it.requested as? ModuleComponentSelector }
                        .filter { it.versionConstraint.strictVersion.isNotBlank() && !dynamisch(it.versionConstraint.strictVersion) }
                        .map { it.moduleIdentifier }
                        .toSet()
                edges.mapNotNull { it.requested as? ModuleComponentSelector }.forEach { s ->
                    val vc = s.versionConstraint
                    val bereik = listOf(vc.requiredVersion, vc.preferredVersion, vc.strictVersion).firstOrNull(::dynamisch)
                    if (bereik != null && s.moduleIdentifier !in vastgezet) {
                        schendingen += "${s.group}:${s.module}:$bereik (${project.path}:$naam)"
                    }
                }
            }
            if (schendingen.isNotEmpty()) {
                throw GradleException(
                    "Niet-vastgezette versiebereiken in de opgeloste graaf; zet ze vast met een strikte constraint (zie site/development/workflows/dependency-updates.md):\n" +
                        schendingen.joinToString("\n") { " - $it" },
                )
            }
        }
    }
}

tasks.bootJar {
    enabled = false
}