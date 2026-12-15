// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

dependencies {
    implementation(project(":manna-api"))
    compileOnly(libs.paper.api)
    compileOnly(libs.itemsadder) { isTransitive = false }

    testImplementation(libs.paper.api)
    testImplementation(libs.itemsadder) { isTransitive = false }
    testImplementation(libs.mockk)
}
