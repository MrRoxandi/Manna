plugins {
    id("manna.kotlin")
    id("manna.test")
    alias(libs.plugins.binaryCompatibility)
    `maven-publish`
}

// The public API of addons and bridges.
kotlin {
    explicitApi()
}

java {
    withSourcesJar()
}

dependencies {
    api(libs.quill.actions)

    compileOnly(libs.paper.api)

    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
}

publishing {
    publications {
        create<MavenPublication>("mannaApi") {
            from(components["java"])
            artifactId = "manna-api"
            pom {
                name.set("Manna API")
                description.set("The public API of the Manna air drop plugin for addons and bridges.")
                url.set("https://github.com/MrRoxandi/Manna")
                licenses {
                    license {
                        name.set("GPL-3.0-or-later")
                        url.set("https://www.gnu.org/licenses/gpl-3.0.txt")
                    }
                }
            }
        }
    }
    // Q-4: the destination of the artifact is the owner's call, so the build publishes only when it is given.
    providers.gradleProperty("mannaApiRepo").orNull?.let { repo ->
        repositories {
            maven {
                name = "mannaApi"
                setUrl(repo)
                if (url.scheme != "file") {
                    credentials {
                        username = providers.gradleProperty("mannaApiRepoUser").orNull
                            ?: System.getenv("MANNA_REPO_USER")
                        password = providers.gradleProperty("mannaApiRepoPassword").orNull
                            ?: System.getenv("MANNA_REPO_PASSWORD")
                    }
                }
            }
        }
    }
}
