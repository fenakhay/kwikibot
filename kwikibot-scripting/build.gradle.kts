plugins {
    id("kwikibot.kotlin-jvm")
    id("kwikibot.published")
}

dependencies {
    api(project(":kwikibot"))
    api(project(":kwikibot-wiktionary"))
    api(libs.kotlin.scripting.common)
    api(libs.kotlin.scripting.jvm)

    implementation(libs.kotlin.scripting.jvm.host)
    implementation(libs.kotlin.scripting.compiler.embeddable)
    implementation(libs.kotlin.compiler.embeddable)
    implementation(libs.kotlin.scripting.dependencies)
    implementation(libs.kotlin.scripting.dependencies.maven)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.mordant)
    implementation(libs.kotlin.logging)
    runtimeOnly(libs.slf4j.simple)

    testImplementation(project(":kwikibot-testkit"))
}

kover {
    currentProject {
        instrumentation {
            excludedClasses.addAll("org.jetbrains.kotlin.*", "kotlin.script.*")
        }
    }
}

tasks.test {
    environment("KWIKIBOT_SCRIPT_CACHE", "none")
}
