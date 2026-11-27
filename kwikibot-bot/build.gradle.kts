import groovy.json.JsonSlurper
import java.security.MessageDigest

plugins {
    id("kwikibot.kotlin-multiplatform")
    id("kwikibot.kotlin-serialization")
    id("kwikibot.published")
}

val cldrPlurals = layout.projectDirectory.file("cldr/plurals.json")
val generatedPluralSource = layout.buildDirectory.dir("generated/cldr/kotlin")

val generatePluralRules =
    tasks.register("generatePluralRules") {
        val cldrPluralsSource =
            "https://raw.githubusercontent.com/unicode-org/cldr-json/49.0.0/cldr-json/cldr-core/supplemental/" +
                "plurals.json"
        val cldrPluralsSha256 = "166cc4c4d7f45a3888c781e4e48974aab40f50bd42e592eacdcc79419f280353"
        val cldrLanguage = "[a-z]{2,3}([-_][A-Za-z0-9]+)*"
        val cldrCondition = "[a-z0-9 =!%.,]*"
        description =
            "Writes CLDR's cardinal plural rules out as Kotlin, from cldr/plurals.json, which must be " +
                "$cldrPluralsSource byte for byte."
        group = "build"

        val input = cldrPlurals
        val output = generatedPluralSource
        inputs.file(input).withPathSensitivity(PathSensitivity.NONE).withPropertyName("plurals")
        outputs.dir(output)

        doLast {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.asFile.readBytes())
            val sha256 = digest.joinToString("") { "%02x".format(it) }
            if (sha256 != cldrPluralsSha256) {
                throw GradleException(
                    "cldr/plurals.json has SHA-256 $sha256, not $cldrPluralsSha256 of $cldrPluralsSource; " +
                        "update both together when moving to a new CLDR release"
                )
            }
            val supplemental = (JsonSlurper().parse(input.asFile) as Map<*, *>)["supplemental"] as Map<*, *>
            val version = (supplemental["version"] as Map<*, *>)["_cldrVersion"]
            val cardinal = supplemental["plurals-type-cardinal"] as Map<*, *>
            val order = listOf("zero", "one", "two", "few", "many")

            val languages =
                cardinal.entries
                    .sortedBy { it.key as String }
                    .joinToString(",\n") { (language, rules) ->
                        if (!Regex(cldrLanguage).matches(language as String)) {
                            throw GradleException(
                                "cldr/plurals.json names a language '$language' CLDR does not"
                            )
                        }
                        val conditions =
                            (rules as Map<*, *>)
                                .entries
                                .map { (key, rule) ->
                                    (key as String).removePrefix("pluralRule-count-") to
                                        (rule as String).substringBefore('@').trim()
                                }
                                .filter { (category, _) -> category != "other" }
                                .onEach { (category, condition) ->
                                    if (category !in order || !Regex(cldrCondition).matches(condition)) {
                                        throw GradleException(
                                            "cldr/plurals.json has a rule for $language that is not CLDR's grammar: " +
                                                "$category: $condition"
                                        )
                                    }
                                }
                                .sortedBy { (category, _) -> order.indexOf(category) }
                                .joinToString(", ") { (category, condition) ->
                                    "\"$category\" to \"$condition\""
                                }
                        val list =
                            if (conditions.isEmpty()) "emptyList<Pair<String, String>>()"
                            else "listOf($conditions)"
                        "        \"$language\" to $list"
                    }

            val target = output.get().asFile.resolve("com/fenakhay/kwikibot/bot/fix")
            target.mkdirs()
            target
                .resolve("PluralRuleData.kt")
                .writeText(
                    "package com.fenakhay.kwikibot.bot.fix\n\n" +
                        "/**\n" +
                        " * CLDR $version's cardinal plural rules, written out from `cldr/plurals.json`: each language's\n" +
                        " * categories besides `other`, in CLDR's order, with the condition that selects each.\n" +
                        " */\n" +
                        "internal val CARDINAL_RULES: Map<String, List<Pair<String, String>>> =\n" +
                        "    mapOf(\n" +
                        languages +
                        ",\n    )\n"
                )
        }
    }

kotlin {
    sourceSets {
        commonMain {
            kotlin.srcDir(generatePluralRules)

            dependencies {
                api(project(":kwikibot-client"))

                implementation(libs.kotlin.logging)
                implementation(libs.ktoml.core)
                implementation(libs.kotlin.multiplatform.diff)
            }
        }

        commonTest.dependencies {
            implementation(project(":kwikibot-testkit"))
            implementation(libs.turbine)
        }
    }
}

tasks.named<Test>("liveTest") {
    listOf(
            "KWIKI_MEDIAWIKI",
            "KWIKI_MEDIAWIKI_ACCOUNT",
            "KWIKI_MEDIAWIKI_BOT",
            "KWIKI_MEDIAWIKI_BOT_PASSWORD",
        )
        .forEach { name -> environment(name, providers.environmentVariable(name).getOrElse("")) }
}
