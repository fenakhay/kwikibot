plugins {
    id("kwikibot.kotlin-multiplatform")
    id("kwikibot.published")
}

kotlin {
    sourceSets {
        commonMain {
            dependencies {
                api(project(":kwikibot-client"))
                api(libs.polyglossa)
            }
        }

        commonTest.dependencies { implementation(project(":kwikibot-testkit")) }
    }
}
