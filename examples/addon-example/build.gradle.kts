// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

dependencies {
    // An addon outside this repository uses io.github.mrroxandi.manna:manna-api instead (see README.md).
    compileOnly(project(":manna-api"))
    compileOnly(libs.paper.api)

    testImplementation(project(":manna-api"))
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
}
