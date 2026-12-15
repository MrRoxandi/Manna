// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

// The bridge to the web map: compiled against its API, loaded by the plugin only when it is there (R-BRG-01).
dependencies {
    implementation(project(":manna-api"))
    compileOnly(libs.paper.api)
    compileOnly(libs.dynmap.api) { isTransitive = false }
    compileOnly(libs.dynmap.core) { isTransitive = false }

    testImplementation(libs.paper.api)
    testImplementation(libs.dynmap.api) { isTransitive = false }
    testImplementation(libs.dynmap.core) { isTransitive = false }
    testImplementation(libs.mockk)
}
