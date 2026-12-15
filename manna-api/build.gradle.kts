// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
    alias(libs.plugins.binaryCompatibility)
    alias(libs.plugins.mavenPublish)
}

// The public API of addons and bridges.
kotlin {
    explicitApi()
}

dependencies {
    api(libs.quill.actions)

    compileOnly(libs.paper.api)

    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
}

// Maven Central through the Central Portal. Credentials and the signing key come from
// ORG_GRADLE_PROJECT_mavenCentralUsername, ..._mavenCentralPassword, ..._signingInMemoryKey and
// ..._signingInMemoryKeyPassword; publishToMavenLocal, which JitPack runs, needs none of them.
mavenPublishing {
    publishToMavenCentral(automaticRelease = true)
    if (providers.gradleProperty("signingInMemoryKey").isPresent) signAllPublications()
    coordinates("io.github.mrroxandi.manna", "manna-api", version.toString())
    pom {
        name.set("Manna API")
        description.set("The public API of the Manna air drop plugin for addons and bridges.")
        inceptionYear.set("2026")
        url.set("https://github.com/MrRoxandi/Manna")
        licenses {
            license {
                name.set("GPL-3.0-or-later")
                url.set("https://www.gnu.org/licenses/gpl-3.0.html")
            }
        }
        developers {
            developer {
                id.set("MrRoxandi")
                name.set("Roxandi")
                url.set("https://github.com/MrRoxandi")
            }
        }
        scm {
            url.set("https://github.com/MrRoxandi/Manna")
            connection.set("scm:git:https://github.com/MrRoxandi/Manna.git")
            developerConnection.set("scm:git:ssh://git@github.com/MrRoxandi/Manna.git")
        }
    }
}
