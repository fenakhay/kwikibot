import org.gradle.api.publish.maven.MavenPublication
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    id("kwikibot.dokka")
    `maven-publish`
    signing
    id("com.gradleup.nmcp")
}

pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
    extensions.configure<JavaPluginExtension> { withSourcesJar() }

    publishing.publications.create<MavenPublication>("maven") { from(components["java"]) }

    extensions.configure<KotlinJvmProjectExtension> {
        @OptIn(ExperimentalAbiValidation::class) abiValidation()
    }
}

pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
    extensions.configure<KotlinMultiplatformExtension> {
        @OptIn(ExperimentalAbiValidation::class) abiValidation()
    }
}

/**
 * The publications whose javadoc jar holds the module's Dokka documentation: the root of a multiplatform
 * module and the one publication of a JVM module. A multiplatform module's platform publications would
 * otherwise each repeat it, and Maven Central counts every copy against the monthly publishing size.
 */
val documentedPublications = setOf("kotlinMultiplatform", "maven")

publishing {
    publications.withType<MavenPublication>().configureEach {
        val publication = name
        val javadocJar =
            tasks.register<Jar>("${publication}JavadocJar") {
                group = "documentation"
                archiveClassifier.set("javadoc")
                archiveAppendix.set(publication)
                destinationDirectory.set(layout.buildDirectory.dir("javadoc/$publication"))
                if (publication in documentedPublications) {
                    description = "Documentation jar for the $publication publication, built from the KDoc."
                    from(tasks.named("dokkaGeneratePublicationHtml"))
                    exclude("dokka-configuration.json")
                } else {
                    description = "Placeholder documentation jar for the $publication publication."
                    from(rootProject.layout.projectDirectory.file("dokka/placeholder/README.md"))
                }
            }
        artifact(javadocJar)

        pom {
            name.set(project.name)
            description.set(
                "kwikibot — a Kotlin Multiplatform library for writing MediaWiki bots (${project.name})",
            )
            url.set("https://github.com/fenakhay/kwikibot")

            licenses {
                license {
                    name.set("Mozilla Public License 2.0")
                    url.set("https://www.mozilla.org/en-US/MPL/2.0/")
                }
            }

            developers {
                developer {
                    id.set("fenakhay")
                    name.set("Fenakhay")
                    url.set("https://github.com/fenakhay")
                }
            }

            scm {
                url.set("https://github.com/fenakhay/kwikibot")
                connection.set("scm:git:https://github.com/fenakhay/kwikibot.git")
                developerConnection.set("scm:git:ssh://git@github.com/fenakhay/kwikibot.git")
            }
        }
    }

    repositories {
        val githubUser = providers.gradleProperty("gpr.user")
            .orElse(providers.environmentVariable("GITHUB_ACTOR"))
        val githubToken = providers.gradleProperty("gpr.token")
            .orElse(providers.environmentVariable("GITHUB_TOKEN"))

        if (githubUser.isPresent && githubToken.isPresent) {
            maven {
                name = "GitHubPackages"
                url = uri("https://maven.pkg.github.com/fenakhay/kwikibot")
                credentials {
                    username = githubUser.get()
                    password = githubToken.get()
                }
            }
        }
    }
}

signing {
    val key = providers.environmentVariable("SIGNING_KEY")
    val password = providers.environmentVariable("SIGNING_PASSWORD")

    if (key.isPresent && password.isPresent) {
        useInMemoryPgpKeys(key.get(), password.get())
        sign(publishing.publications)
    }
}
