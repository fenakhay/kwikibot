plugins {
    id("kwikibot.kotlin-jvm")
    application
}

/**
 * The SLF4J binding the program logs through. The library logs through SLF4J and ships no binding, so a
 * program chooses one. Without one, SLF4J prints a warning and drops every log line.
 */
val logBinding = libs.slf4j.simple

dependencies {
    implementation(project(":kwikibot-bot"))
    runtimeOnly(logBinding)

    testImplementation(project(":kwikibot-testkit"))
    testImplementation(libs.kotlinx.serialization.json)
}

application {
    mainClass.set("com.fenakhay.kwikibot.examples.compounds.CompoundsKt")
    applicationName = "compounds"
}
