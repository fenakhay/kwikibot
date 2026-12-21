import org.gradle.accessors.dm.LibrariesForLibs
import org.gradle.api.tasks.compile.JavaCompile
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("kwikibot.code-quality")
    id("kwikibot.dokka")
    id("org.jetbrains.kotlinx.kover")
    `java-library`
}

val libs = the<LibrariesForLibs>()

kotlin {
    explicitApi()
    jvmToolchain(25)
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
        freeCompilerArgs.addAll("-Xjdk-release=21", "-Xname-based-destructuring=name-mismatch")
        allWarningsAsErrors.set(true)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
}

val implementationTitle = project.name
val implementationVersion = project.version.toString()

tasks.withType<Jar>().configureEach {
    manifest {
        attributes(
            "Implementation-Title" to implementationTitle,
            "Implementation-Version" to implementationVersion,
        )
    }
}

dependencies {
    "testImplementation"(platform(libs.junit.bom))
    "testImplementation"(kotlin("test"))
    "testImplementation"(libs.junit.jupiter)
    "testImplementation"(libs.kotest.assertions)
    "testImplementation"(libs.kotlinx.coroutines.test)
    "testRuntimeOnly"(libs.junit.platform.launcher)
    "testRuntimeOnly"(libs.slf4j.simple)
}

tasks.named<KotlinCompile>("compileTestKotlin") {
    compilerOptions.optIn.add("kotlinx.coroutines.ExperimentalCoroutinesApi")
}

tasks.withType<Test>().configureEach {
    if (name != "liveTest") {
        useJUnitPlatform { excludeTags("live") }
    }
}

/**
 * The tests log through SLF4J at its finest level, into a file, so that what a log statement builds runs
 * and is covered, and nothing a test reads from the standard streams changes.
 */
tasks.withType<Test>().configureEach {
    val log = layout.buildDirectory.file("tmp/$name/slf4j.log").get().asFile
    systemProperty("org.slf4j.simpleLogger.defaultLogLevel", "trace")
    systemProperty("org.slf4j.simpleLogger.logFile", log.absolutePath)
    doFirst { log.parentFile.mkdirs() }
}

kover {
    currentProject {
        instrumentation {
            disabledForTestTasks.add("liveTest")
        }
    }
    reports {
        filters {
            excludes {
                classes("*\$DefaultImpls")
                annotatedBy("com.fenakhay.kwikibot.*.NotCoverable")
            }
        }
    }
}

tasks.register<Test>("liveTest") {
    description = "Runs the tests that talk to a real wiki. Reads production wikis; writes only to test.wikipedia.org."
    group = "verification"

    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform { includeTags("live") }
    environment("KWIKI_LIVE", "1")
    outputs.upToDateWhen { false }

    failOnNoDiscoveredTests = false
}
