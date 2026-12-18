@file:OptIn(KotlinNativeCacheApi::class)

import java.net.URI
import org.jetbrains.kotlin.gradle.plugin.mpp.DisableCacheInKotlinVersion
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeCacheApi
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import org.jetbrains.kotlin.konan.target.Family
import org.jetbrains.kotlin.konan.target.HostManager

plugins {
    id("kwikibot.kotlin-multiplatform-base")
}

val bundledScripts = layout.projectDirectory.dir("scripts")
val generatedScriptSource = layout.buildDirectory.dir("generated/scripts/kotlin")

val generateBundledScripts =
    tasks.register("generateBundledScripts") {
        description = "Writes the bot scripts in scripts/ out as Kotlin, for kwikibot run to find by name."
        group = "build"

        val input = bundledScripts
        val output = generatedScriptSource
        inputs.dir(input).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("scripts")
        outputs.dir(output)

        doLast {
            val literal = { text: String ->
                buildString {
                    append('"')
                    for (char in text) {
                        when (char) {
                            '\\',
                            '"',
                            '$' -> append('\\').append(char)
                            '\n' -> append("\\n")
                            '\r' -> append("\\r")
                            '\t' -> append("\\t")
                            else -> append(char)
                        }
                    }
                    append('"')
                }
            }
            val scripts =
                input.asFile
                    .listFiles { file -> file.name.endsWith(".bot.kts") }
                    .orEmpty()
                    .sortedBy { it.name }
                    .map { file ->
                        val name = file.name.removeSuffix(".bot.kts")
                        if (!Regex("[a-z][a-z0-9-]*").matches(name)) {
                            throw GradleException("scripts/${file.name} needs a lowercase name")
                        }
                        val text = file.readText()
                        val lines = text.lines()
                        if (lines.firstOrNull() != "/**") {
                            throw GradleException(
                                "scripts/${file.name} must open with a KDoc saying what it does"
                            )
                        }
                        val summary = lines[1].removePrefix(" *").trim()
                        "        BundledScript(${literal(name)}, ${literal(summary)}, ${literal(text)})"
                    }
            val target = output.get().asFile.resolve("com/fenakhay/kwikibot/cli")
            target.mkdirs()
            target
                .resolve("BundledScriptData.kt")
                .writeText(
                    "package com.fenakhay.kwikibot.cli\n\n" +
                        "/** The bot scripts in `scripts/`, which `kwikibot run` finds by name. */\n" +
                        "internal val BUNDLED_SCRIPTS: List<BundledScript> =\n" +
                        "    listOf(\n" +
                        scripts.joinToString(",\n") +
                        ",\n    )\n"
                )
        }
    }

kotlin {
    targets.withType<KotlinNativeTarget>().configureEach {
        binaries.executable {
            baseName = "kwikibot"
            entryPoint = "com.fenakhay.kwikibot.cli.main"
        }
    }

    if (HostManager.hostIsLinux) {
        linuxX64()
            .binaries
            .matching { it.buildType == NativeBuildType.DEBUG }
            .configureEach {
                disableNativeCache(
                    DisableCacheInKotlinVersion.`2_5_0`,
                    "clikt and clikt-mordant both define Context.selfAndAncestors, and ld.lld refuses the two copies " +
                        "when each library is cached on its own",
                    URI("https://youtrack.jetbrains.com/issue/KT-81760"),
                )
            }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateBundledScripts)
        }

        commonMain.dependencies {
            implementation(project(":kwikibot-bot"))
            implementation(project(":kwikibot-wiktionary"))
            implementation(libs.clikt)
            implementation(libs.kotlin.logging)
        }

        jvmMain.dependencies {
            runtimeOnly(libs.slf4j.simple)
        }

        commonTest.dependencies {
            implementation(libs.ktor.client.mock)
            implementation(libs.kotlincrypto.sha1)
            implementation(libs.kotlincrypto.sha2)
        }

        jvmTest.dependencies {
            implementation(project(":kwikibot-scripting"))
        }
    }
}

kover {
    currentProject {
        instrumentation {
            excludedClasses.addAll("org.jetbrains.kotlin.*", "kotlin.script.*")
        }
    }
}

val packageVersion = version.toString().substringBefore("-")

kotlin.targets.withType<KotlinNativeTarget>().configureEach {
    val family = konanTarget.family
    val platform =
        when (family) {
            Family.OSX -> "macos"
            Family.LINUX -> "linux"
            Family.MINGW -> "windows"
            else -> error("no archive for $family")
        }
    val classifier = "$platform-${konanTarget.architecture.name.lowercase()}"
    val executable = binaries.getExecutable(NativeBuildType.RELEASE)
    val fileName = if (family == Family.MINGW) "kwikibot.exe" else "kwikibot"

    val archiveSetup: AbstractArchiveTask.() -> Unit = {
        group = "distribution"
        description = "Packs the release kwikibot executable for $classifier."

        archiveBaseName.set("kwikibot")
        archiveVersion.set(packageVersion)
        archiveClassifier.set(classifier)
        destinationDirectory.set(layout.buildDirectory.dir("distributions"))

        from(executable.linkTaskProvider) {
            include(executable.outputFile.name)
            rename { fileName }
            filePermissions { unix("rwxr-xr-x") }
        }
    }

    if (family == Family.MINGW) {
        tasks.register<Zip>("${name}AppArchive", archiveSetup)
    } else {
        tasks.register<Tar>("${name}AppArchive") {
            compression = Compression.GZIP
            archiveSetup()
        }
    }
}
