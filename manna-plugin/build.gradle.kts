plugins {
    id("manna.kotlin")
    id("manna.test")
    id("com.gradleup.shadow")
    id("xyz.jpenilla.run-paper")
}

dependencies {
    implementation(project(":manna-core"))

    compileOnly(libs.paper.api)

    testImplementation(project(":manna-api"))
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
}

// The plugin version lives only in the build, not in the resources.
tasks.processResources {
    val pluginVersion = project.version.toString()
    inputs.property("version", pluginVersion)
    filesMatching("paper-plugin.yml") {
        expand("version" to pluginVersion)
    }
}

// The shaded jar is the plugin and takes the plain name.
tasks.jar {
    archiveClassifier = "plain"
}

tasks.shadowJar {
    archiveClassifier = ""
    // Kotlin stdlib, sqlite-jdbc and HikariCP come from the Paper library loader.
    dependencies {
        exclude(dependency("org.jetbrains.kotlin:.*"))
        exclude(dependency("org.jetbrains:annotations"))
    }
    val libs = "dev.roxandi.manna.libs"
    relocate("dev.roxandi.quill", "$libs.quill")
    relocate("org.snakeyaml.engine", "$libs.snakeyaml")
    relocate("org.apache.commons.jexl3", "$libs.jexl")
    relocate("org.apache.commons.logging", "$libs.logging")
    relocate("org.incendo.cloud", "$libs.cloud")
    relocate("io.leangen.geantyref", "$libs.geantyref")
    mergeServiceFiles()
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

// The loader runs before the plugin libraries exist, so a unit test cannot construct its
// MavenLibraryResolver: the Aether connector is supplied by the server. It is exercised by runServer.
kover {
    reports {
        filters {
            excludes {
                classes("dev.roxandi.manna.plugin.MannaPluginLoader")
            }
        }
    }
}

// The newest 1.21 by default; the supported range is 1.21.4+ and 26.x.
tasks.runServer {
    minecraftVersion("1.21.11")
}
