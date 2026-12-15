// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

// The bridge to WorldGuard: compiled against its API, loaded by the plugin only when it is there (R-BRG-01).
dependencies {
    implementation(project(":manna-api"))
    compileOnly(libs.paper.api)
    // Paper brings guava, gson and fastutil; the versions WorldGuard asks for must not fight them.
    compileOnly(libs.worldguard) { excludeShared() }

    testImplementation(libs.paper.api)
    testImplementation(libs.worldguard) { excludeShared() }
    testImplementation(libs.mockk)
}

fun ExternalModuleDependency.excludeShared() {
    exclude(group = "com.google.guava")
    exclude(group = "com.google.code.gson")
    exclude(group = "it.unimi.dsi")
}
