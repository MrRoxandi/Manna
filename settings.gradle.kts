// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    // The toolchain of the build is Java 21; Gradle provisions it when missing.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "Manna"

include(
    "manna-api",
    "manna-claims",
    "manna-engine",
    "manna-discord",
    "manna-bridge-placeholderapi",
    "manna-bridge-miniplaceholders",
    "manna-bridge-worldguard",
    "manna-bridge-worldedit",
    "manna-bridge-vault",
    "manna-bridge-lands",
    "manna-bridge-towny",
    "manna-bridge-griefprevention",
    "manna-bridge-huskclaims",
    "manna-bridge-craftengine",
    "manna-bridge-itemsadder",
    "manna-bridge-nexo",
    "manna-bridge-bettermodel",
    "manna-bridge-roseloot",
    "manna-bridge-mythicmobs",
    "manna-bridge-realisticseasons",
    "manna-bridge-bluemap",
    "manna-bridge-squaremap",
    "manna-bridge-dynmap",
    "manna-bridge-pl3xmap",
    "manna-core",
    "manna-plugin",
    "manna-testkit",
    "manna-architecture-tests",
    "manna-benchmarks",
    "addon-example",
)
project(":addon-example").projectDir = file("examples/addon-example")

dependencyResolutionManagement {
    // gradle/libs.versions.toml is imported by hand below, so it can take an override.
    defaultLibrariesExtensionName = "unusedDefaultLibs"
    versionCatalogs {
        create("libs") {
            from(files("gradle/libs.versions.toml"))
            // -PpaperVersion=<version> compiles against another Paper, e.g. paperLatest in CI.
            providers.gradleProperty("paperVersion").orNull?.let { version("paper", it) }
        }
    }
    repositories {
        maven("https://jitpack.io") { content { includeGroupByRegex("com\\.github\\..*") } }
        maven("https://repo.incredibleplugins.com/releases/") { content { includeGroup("com.incredibleplugins") } }
        maven("https://repo.glaremasters.me/repository/towny/") { content { includeGroup("com.palmergames.bukkit.towny") } }
        maven("https://repo.william278.net/releases/") { content { includeGroup("net.william278.huskclaims") } }
        maven("https://repo.extendedclip.com/releases/")
        maven("https://repo.helpch.at/releases/")
        maven("https://maven.enginehub.org/repo/")
        maven("https://repo.momirealms.net/releases/")
        maven("https://repo.nexomc.com/releases/") { content { includeGroup("com.nexomc") } }
        maven("https://repo.rosewooddev.io/repository/public/")
        maven("https://mvn.lumine.io/repository/maven-public/")
        maven("https://repo.bluecolored.de/releases/")
        maven("https://repo.mikeprimm.com/")
        maven("https://api.modrinth.com/maven")
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
    }
}
