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
    compileOnly(libs.pl3xmap) { isTransitive = false }

    testImplementation(libs.paper.api)
    testImplementation(libs.pl3xmap) { isTransitive = false }
    testImplementation(libs.mockk)
}
