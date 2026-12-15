// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

// The bridge to BetterModel: compiled against its API, loaded by the plugin only when it is there (R-BRG-01).
// The 2.x line is the last one built for Java 21, which the server of Manna runs.
dependencies {
    implementation(project(":manna-api"))
    compileOnly(libs.paper.api)
    compileOnly(libs.bettermodel.api) { isTransitive = false }
    compileOnly(libs.bettermodel.bukkit) { isTransitive = false }

    testImplementation(libs.paper.api)
    testImplementation(libs.bettermodel.api) { isTransitive = false }
    testImplementation(libs.bettermodel.bukkit) { isTransitive = false }
    testImplementation(libs.mockk)
}
