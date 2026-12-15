// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

// The bridge to CraftEngine: compiled against its API, loaded by the plugin only when it is there (R-BRG-01).
dependencies {
    implementation(project(":manna-api"))
    compileOnly(libs.paper.api)
    // Only the API classes; what CraftEngine needs at run time is inside its own jar.
    compileOnly(libs.craftengine.core) { isTransitive = false }
    compileOnly(libs.craftengine.bukkit) { isTransitive = false }

    testImplementation(libs.paper.api)
    testImplementation(libs.craftengine.core) { isTransitive = false }
    testImplementation(libs.craftengine.bukkit) { isTransitive = false }
    testImplementation(libs.mockk)
}
