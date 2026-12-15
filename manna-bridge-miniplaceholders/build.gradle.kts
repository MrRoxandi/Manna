// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

// The bridge to miniplaceholders: compiled against its API, loaded by the plugin only when it is enabled (R-BRG-01).
dependencies {
    implementation(project(":manna-api"))
    compileOnly(libs.paper.api)
    compileOnly(libs.miniplaceholders)

    testImplementation(libs.paper.api)
    testImplementation(libs.miniplaceholders)
    testImplementation(libs.mockk)
}
