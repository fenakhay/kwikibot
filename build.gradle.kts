import groovy.util.Node
import groovy.xml.XmlParser
import kotlinx.kover.gradle.plugin.dsl.CoverageUnit
import kotlinx.kover.gradle.plugin.dsl.GroupingEntityType

plugins {
    base
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.nmcp.aggregation)
    alias(libs.plugins.kover)
    alias(libs.plugins.spotless) apply false
    id("kwikibot.nodejs")
    id("kwikibot.dokka")
}

group = "com.fenakhay.kwikibot"
version = providers.gradleProperty("releaseVersion").orNull ?: "0.0.0-SNAPSHOT"

val publishedModules = sortedSetOf<String>()

subprojects {
    group = rootProject.group
    version = rootProject.version

    pluginManager.withPlugin("kwikibot.published") { publishedModules += path }
}

nmcpAggregation {
    centralPortal {
        username = providers.environmentVariable("CENTRAL_PORTAL_USERNAME")
        password = providers.environmentVariable("CENTRAL_PORTAL_PASSWORD")
        publishingType = "USER_MANAGED"
    }
}

val covered = listOf(
    ":kwikibot-model",
    ":kwikibot-wikitext",
    ":kwikibot-net",
    ":kwikibot-protocol",
    ":kwikibot-client",
    ":kwikibot-wikibase",
    ":kwikibot-wiktionary",
    ":kwikibot-bot",
    ":kwikibot-fleet",
    ":kwikibot-testkit",
    ":kwikibot-bindings",
    ":kwikibot-cli",
    ":kwikibot-tools",
    ":kwikibot-benchmarks",
)

kover {
    reports {
        filters {
            excludes {
                classes($$"*$DefaultImpls")
                annotatedBy("com.fenakhay.kwikibot.*.NotCoverable")
            }
        }

        verify {
            rule("coverage overall") {
                groupBy = GroupingEntityType.APPLICATION
                bound {
                    minValue = 100
                    coverageUnits = CoverageUnit.LINE
                }
                bound {
                    minValue = 99
                    coverageUnits = CoverageUnit.BRANCH
                }
            }
        }
    }
}

/**
 * The annotation whose line the serialization plugin's constructor is counted on. For a class whose every
 * property has a default, that constructor still checks for missing required properties, against a mask of
 * none, so one of its branches can never be taken; the coverage tasks let such a line miss that one branch
 * and nothing more.
 */
val serializationAnnotation = "@Serializable"
val coverageReport = layout.buildDirectory.file("reports/kover/report.xml")

val coverageByModule = tasks.register("coverageByModule") {
    group = "verification"
    description =
        "Fails when any module misses a line or a branch, apart from the one branch the serialization " +
            "plugin's constructor can never take."

    dependsOn(tasks.named("koverXmlReport"))
    val report = coverageReport
    val generated = serializationAnnotation
    val root = layout.projectDirectory.asFile

    doLast {
        val covered = mutableMapOf<Pair<String, String>, Int>()
        val total = mutableMapOf<Pair<String, String>, Int>()

        @Suppress("UNCHECKED_CAST")
        fun Node.nodes(name: String): List<Node> = (children() as List<Node>).filter { it.name() == name }

        fun Node.count(unit: String, of: String): Int =
            nodes("counter").filter { it.attribute("type") == unit }.sumOf { (it.attribute(of) as String).toInt() }

        XmlParser().parse(report.get().asFile).nodes("package").forEach { pkg ->
            val path = pkg.attribute("name") as String
            val module = path.replace('/', '.').split(".").take(4).joinToString(".")
            val sources = root.resolve("kwikibot-${path.split("/")[3]}/src").listFiles().orEmpty()
                .filterNot { it.name.contains("test", ignoreCase = true) }
            val allowed =
                pkg.nodes("sourcefile").sumOf { sourcefile ->
                    val name = sourcefile.attribute("name") as String
                    val text =
                        sources.map { it.resolve("kotlin/$path/$name") }.firstOrNull { it.isFile }?.readLines().orEmpty()
                    sourcefile.nodes("line").count { line ->
                        (line.attribute("mb") as String).toInt() > 0 &&
                            text.getOrNull((line.attribute("nr") as String).toInt() - 1)?.trim() == generated
                    }
                }
            listOf("LINE", "BRANCH").forEach { unit ->
                val key = module to unit
                val excused = if (unit == "BRANCH") allowed else 0
                covered[key] = (covered[key] ?: 0) + pkg.count(unit, "covered")
                total[key] = (total[key] ?: 0) + pkg.count(unit, "covered") + pkg.count(unit, "missed") - excused
            }
        }

        val short = total.keys.sortedWith(compareBy({ it.first }, { it.second })).mapNotNull { key ->
            val (module, unit) = key
            val count = total.getValue(key)
            if (count == 0) return@mapNotNull null
            val missed = count - covered.getValue(key)
            val percent = 100.0 * covered.getValue(key) / count
            logger.lifecycle("%-44s %-6s %5.1f%% %6d missed".format(module, unit.lowercase(), percent, missed))
            if (missed > 0) "$module ${unit.lowercase()} misses $missed of $count" else null
        }

        if (short.isNotEmpty()) {
            error("not every line and branch is covered: ${short.joinToString("; ")}")
        }
    }
}

tasks.register("coverageGaps") {
    group = "verification"
    description =
        "Lists every line no test runs, every line with a branch no test takes and every method no test " +
            "calls. -Pmodule=<name> narrows it to one module, named by the last part of its package."

    dependsOn(tasks.named("koverXmlReport"))
    val report = coverageReport
    val only = providers.gradleProperty("module")
    val root = layout.projectDirectory.asFile
    val generated = serializationAnnotation

    doLast {
        val wanted = only.orNull
        var lines = 0
        var branches = 0

        @Suppress("UNCHECKED_CAST")
        fun Node.nodes(name: String): List<Node> = (children() as List<Node>).filter { it.name() == name }

        fun Node.count(unit: String, of: String): Int =
            nodes("counter").filter { it.attribute("type") == unit }.sumOf { (it.attribute(of) as String).toInt() }

        fun Node.missed(unit: String): Int = count(unit, "missed")

        XmlParser().parse(report.get().asFile).nodes("package").forEach { pkg ->
            val path = pkg.attribute("name") as String
            val module = path.split("/").getOrNull(3)
            if (module == null || (wanted != null && module != wanted)) return@forEach
            val sources = root.resolve("kwikibot-$module/src").listFiles().orEmpty()
                .filterNot { it.name.contains("test", ignoreCase = true) }

            fun file(name: String): File? = sources.map { it.resolve("kotlin/$path/$name") }.firstOrNull { it.isFile }

            fun shown(name: String): String = file(name)?.relativeTo(root)?.invariantSeparatorsPath ?: "$path/$name"

            pkg.nodes("sourcefile").forEach { sourcefile ->
                val name = sourcefile.attribute("name") as String
                val source = shown(name)
                val text = file(name)?.readLines().orEmpty()
                sourcefile.nodes("line").forEach { line ->
                    val number = (line.attribute("nr") as String).toInt()
                    var missed = (line.attribute("mb") as String).toInt()
                    val taken = (line.attribute("cb") as String).toInt()
                    if (missed > 0 && text.getOrNull(number - 1)?.trim() == generated) missed--
                    branches += missed
                    when {
                        missed > 0 -> logger.lifecycle("$source:$number [$missed/${missed + taken}]")
                        line.attribute("ci") == "0" && line.attribute("mi") != "0" -> {
                            lines++
                            logger.lifecycle("$source:$number [line]")
                        }
                    }
                }
            }

            pkg.nodes("class").forEach { type ->
                val source = shown(type.attribute("sourcefilename") as String)
                val name = (type.attribute("name") as String).substringAfterLast('/')
                val uncalled = type.nodes("method").filter { it.missed("LINE") > 0 && it.count("LINE", "covered") == 0 }
                uncalled.forEach { method ->
                    logger.lifecycle("$source $name.${method.attribute("name")} [method]")
                }
            }
        }

        logger.lifecycle("$branches branches and $lines lines not covered")
    }
}

val aggregatedModules = listOf(
    ":kwikibot",
    ":kwikibot-model",
    ":kwikibot-wikitext",
    ":kwikibot-net",
    ":kwikibot-protocol",
    ":kwikibot-client",
    ":kwikibot-wikibase",
    ":kwikibot-wiktionary",
    ":kwikibot-bot",
    ":kwikibot-fleet",
    ":kwikibot-testkit",
    ":kwikibot-scripting",
)

dokka {
    moduleName = "kwikibot"
}

val checkPublishedModules = tasks.register("checkPublishedModules") {
    group = "verification"
    description = "Fails when a module that applies kwikibot.published would not reach the Central Portal."

    val published = publishedModules
    val aggregated = aggregatedModules.toSet()

    doLast {
        val missing = published - aggregated
        check(missing.isEmpty()) { "published, but not in the nmcp aggregation: $missing" }
    }
}

tasks.named("check") {
    dependsOn(tasks.named("koverVerify"), coverageByModule, checkPublishedModules)
}

dependencies {
    covered.forEach { kover(project(it)) }

    aggregatedModules.forEach {
        nmcpAggregation(project(it))
        dokka(project(it))
    }
}
