plugins {
    id("manna.kotlin")
    id("manna.test")
    id("com.gradleup.shadow")
    id("xyz.jpenilla.run-paper")
}

dependencies {
    implementation(project(":manna-core"))

    compileOnly(libs.paper.api)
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

// The newest 1.21 by default; the supported range is 1.21.4+ and 26.x.
tasks.runServer {
    minecraftVersion("1.21.11")
}
