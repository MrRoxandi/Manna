// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

// The bridge to RealisticSeasons (R-BRG-01). Its API is not published to any repository, so the bridge calls it by
// reflection and needs nothing of it to compile.
dependencies {
    implementation(project(":manna-api"))
    compileOnly(libs.paper.api)

    testImplementation(libs.paper.api)
    testImplementation(libs.mockk)
}
