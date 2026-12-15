// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
    id("com.gradleup.shadow")
    id("xyz.jpenilla.run-paper")
    id("com.modrinth.minotaur")
    id("io.papermc.hangar-publish-plugin")
}

dependencies {
    implementation(project(":manna-api"))
    implementation(project(":manna-core"))
    implementation(project(":manna-engine"))
    implementation(project(":manna-bridge-placeholderapi"))
    implementation(project(":manna-bridge-miniplaceholders"))
    implementation(project(":manna-bridge-worldguard"))
    implementation(project(":manna-bridge-worldedit"))
    implementation(project(":manna-bridge-lands"))
    implementation(project(":manna-bridge-towny"))
    implementation(project(":manna-bridge-griefprevention"))
    implementation(project(":manna-bridge-huskclaims"))
    implementation(project(":manna-bridge-craftengine"))
    implementation(project(":manna-bridge-itemsadder"))
    implementation(project(":manna-bridge-nexo"))
    implementation(project(":manna-bridge-vault"))
    implementation(project(":manna-bridge-bettermodel"))
    implementation(project(":manna-bridge-roseloot"))
    implementation(project(":manna-bridge-mythicmobs"))
    implementation(project(":manna-bridge-realisticseasons"))
    implementation(project(":manna-bridge-bluemap"))
    implementation(project(":manna-bridge-squaremap"))
    implementation(project(":manna-bridge-dynmap"))
    implementation(project(":manna-bridge-pl3xmap"))

    compileOnly(libs.paper.api)

    testImplementation(project(":manna-api"))
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
    // The Paper library loader supplies these on a server; the tests need them on the classpath.
    testRuntimeOnly(libs.exposed.core)
    testRuntimeOnly(libs.exposed.jdbc)
    testRuntimeOnly(libs.hikaricp)
    testRuntimeOnly(libs.sqlite.jdbc)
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
    // Quill stays in place: MannaExtension hands its types to addons, so a moved package would break them.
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
                // The library loader and the content validator run outside the tests: runServer and validateContent.
                classes(
                    "dev.roxandi.manna.plugin.MannaPluginLoader",
                    "dev.roxandi.manna.plugin.tools.*",
                )
            }
        }
    }
}

val validateContent by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Compiles the bundled content and docs/examples; any diagnostic fails the task."
    dependsOn(tasks.named("classes"))
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("dev.roxandi.manna.plugin.tools.ValidateContentKt")
    val content =
        layout.projectDirectory
            .dir("src/main/resources/content")
            .asFile
    args(content.path, rootProject.file("docs/examples").path, file("content-loadtest").path)
}

tasks.named("check") {
    dependsOn(validateContent)
}

// The newest 1.21 by default; the supported range is 1.21.4+ and 26.x.
tasks.runServer {
    minecraftVersion("1.21.11")
}

// TESTING section 8: a real Paper with the load profile; the driver in Manna writes the report and stops the server.
val loadTest by tasks.registering(xyz.jpenilla.runpaper.task.RunServer::class) {
    group = "verification"
    description = "Runs 100 drops on a real Paper for three minutes; fails when a tick of Manna takes over 30 ms."
    minecraftVersion("1.21.11")
    pluginJars(tasks.shadowJar.flatMap { it.archiveFile })
    val run = layout.buildDirectory.dir("loadtest-run")
    val report = layout.buildDirectory.file("reports/loadtest/report.md")
    val profile = file("content-loadtest")
    runDirectory(run.get().asFile)
    systemProperty("com.mojang.eula.agree", "true")
    systemProperty("manna.loadtest", report.get().asFile.path)
    args("--nogui")
    doFirst {
        val dir = run.get().asFile
        dir.resolve("plugins/Manna").deleteRecursively()
        dir.resolve("world").deleteRecursively()
        profile.copyRecursively(dir.resolve("plugins/Manna"))
        dir.resolve("eula.txt").writeText("eula=true\n")
        dir.resolve("server.properties").writeText(
            "level-type=minecraft\\:flat\nonline-mode=false\nspawn-protection=0\nview-distance=4\nsimulation-distance=4\n",
        )
        report.get().asFile.delete()
    }
    doLast {
        val text =
            report
                .get()
                .asFile
                .takeIf { it.exists() }
                ?.readText() ?: throw GradleException("no load test report")
        if (!Regex("personal_opens=[1-9][0-9]* personal_takes=[1-9][0-9]*").containsMatchIn(text)) {
            throw GradleException("loadTest did not open and take personal loot")
        }
        val max =
            Regex("max_ms=([0-9.]+)")
                .find(text)
                ?.groupValues
                ?.get(1)
                ?.toDouble()
                ?: throw GradleException("no max in the report")
        if (max > 30.0) throw GradleException("R-PERF-01: a tick of Manna took $max ms, over 30 ms")
        println("loadTest: max $max ms per tick")
    }
}

// Publishing to Modrinth and Hangar runs from the release workflow (.github/workflows/release.yml).
// A version with a hyphen (0.2.0-beta.1) goes to the beta channel, any other to the release channel.
// Tokens and project ids come from the environment, so the tasks fail only when they run without them.
val releaseChannel = if ('-' in project.version.toString()) "beta" else "release"
val supportedVersions = providers.gradleProperty("mannaGameVersions").get().split(',')
val releaseNotes = providers.environmentVariable("RELEASE_NOTES").orElse("")

modrinth {
    token.set(providers.environmentVariable("MODRINTH_TOKEN"))
    projectId.set(providers.environmentVariable("MODRINTH_PROJECT_ID").orElse("manna"))
    versionNumber.set(project.version.toString())
    versionName.set("Manna ${project.version}")
    versionType.set(releaseChannel)
    uploadFile.set(tasks.shadowJar)
    gameVersions.set(supportedVersions)
    loaders.set(listOf("paper", "folia"))
    changelog.set(releaseNotes)
}

hangarPublish {
    publications.register("plugin") {
        version.set(project.version.toString())
        id.set(providers.environmentVariable("HANGAR_PROJECT").orElse("Manna"))
        channel.set(releaseChannel.replaceFirstChar { it.uppercase() })
        changelog.set(releaseNotes)
        apiKey.set(providers.environmentVariable("HANGAR_API_TOKEN"))
        platforms {
            paper {
                jar.set(tasks.shadowJar.flatMap { it.archiveFile })
                platformVersions.set(supportedVersions)
            }
        }
    }
}
